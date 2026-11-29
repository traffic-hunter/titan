package org.traffichunter.titan.dispatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.bootstrap.GlobalShutdownHook;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.resilience.flowcontrol.FlowControlConfiguration;
import org.traffichunter.titan.core.resilience.flowcontrol.MemoryPressureDamper;
import org.traffichunter.titan.core.spi.*;
import org.traffichunter.titan.core.util.OptionKey;

/**
 * Runtime launcher that installs fanout into managed STOMP servers.
 *
 * <p>The core SPI discovers this class as a {@link RuntimeLauncher}. For each STOMP server,
 * before it starts, the launcher builds a gateway and a dispatcher on one path finder. A {@link ManagedServerFanoutAdapter} connects them to the server's STOMP
 * connections and registers {@link StompSendToFanoutHandler} as the SEND handler.</p>
 *
 * <pre>{@code
 * Titan bootstrap
 *      |
 *      v
 * Managed STOMP servers, created but not started
 *      |
 *      v
 * DispatchRuntimeLauncher.start(...)
 *      |
 *      v
 * SEND handler -> Gateway -> queue -> FanoutDispatcher -> StompDispatchExporter
 * }</pre>
 */
@SuppressWarnings("unused")
public final class DispatchRuntimeLauncher implements RuntimeLauncher {

    private static final Logger log = LoggerFactory.getLogger(DispatchRuntimeLauncher.class);

    private static final OptionKey<String> FANOUT_MODE = OptionKey.stringKey("fanout-mode");
    private static final String FANOUT_MODE_VIRTUAL = "virtual";

    private static final OptionKey<Integer> MAX_MESSAGE_BLOCK_SIZE = OptionKey.intKey("max-message-block-size");
    private static final OptionKey<Integer> MAX_MESSAGE_BLOCK_BYTES = OptionKey.intKey("max-message-block-bytes");
    private static final int MESSAGE_BLOCK_SIZE_LIMIT = 64;
    // A connection's write buffer resumes below 32KiB, and one block must fit under that.
    private static final int MESSAGE_BLOCK_BYTES_LIMIT = 32 * 1024;

    /** Closes before the servers stop, so dispatch can still reach open connections. */
    @Override
    public int getOrder() {
        return GlobalShutdownHook.DISPATCH_ORDER;
    }

    @Override
    public List<OptionKey<?>> optionKeys() {
        return List.of(FANOUT_MODE, MAX_MESSAGE_BLOCK_SIZE, MAX_MESSAGE_BLOCK_BYTES);
    }

    /**
     * Connects every STOMP server that has a fanout adapter. Returns all gateways, then all
     * dispatchers, so admission stops everywhere before delivery stops.
     */
    @Override
    public List<AutoCloseable> start(final Settings settings, final List<ConfiguredServer> servers) {
        List<AutoCloseable> gateways = new ArrayList<>();
        List<AutoCloseable> dispatchers = new ArrayList<>();
        try {
            for (ConfiguredServer server : servers) {
                ServerSettings serverSettings = server.settings();
                if (!"stomp".equalsIgnoreCase(serverSettings.protocol())) {
                    continue;
                }
                Map<String, String> protocolOptions = serverSettings.resolvedProtocolOptions();
                checkFanoutMode(protocolOptions);
                int maxMessageBlockSize = MAX_MESSAGE_BLOCK_SIZE.get(
                        protocolOptions, FanoutDispatcher.DEFAULT_MAX_MESSAGE_BLOCK_SIZE);
                if (maxMessageBlockSize < 1 || maxMessageBlockSize > MESSAGE_BLOCK_SIZE_LIMIT) {
                    throw new IllegalStateException(MAX_MESSAGE_BLOCK_SIZE.name() + " must be between 1 and "
                            + MESSAGE_BLOCK_SIZE_LIMIT + ": " + maxMessageBlockSize);
                }
                int maxMessageBlockBytes = MAX_MESSAGE_BLOCK_BYTES.get(
                        protocolOptions, FanoutDispatcher.DEFAULT_MAX_MESSAGE_BLOCK_BYTES);
                if (maxMessageBlockBytes < 1 || maxMessageBlockBytes > MESSAGE_BLOCK_BYTES_LIMIT) {
                    throw new IllegalStateException(MAX_MESSAGE_BLOCK_BYTES.name() + " must be between 1 and "
                            + MESSAGE_BLOCK_BYTES_LIMIT + ": " + maxMessageBlockBytes);
                }

                String protocol = serverSettings.protocol();
                String transport = serverSettings.transport();
                ManagedServer managedServer = server.server();
                ManagedServerFanoutAdapter adapter = findAdapter(protocol, transport, protocolOptions, managedServer);
                if (adapter == null) {
                    continue;
                }

                Gateway installed = adapter.apply(
                        protocol,
                        transport,
                        protocolOptions,
                        managedServer,
                        dispatchExporter -> {
                            Settings.FlowControlSettings flowControl = settings.flowControl();
                            Settings.QueueFlowControlSettings queue = flowControl.queue();
                            long maxPendingBytes = flowControl.enabled() && queue.enabled()
                                    ? queue.maxPendingBytes()
                                    : DispatcherQueue.DEFAULT_MAX_PENDING_BYTES;
                            long resumePendingBytes = flowControl.enabled() && queue.enabled()
                                    ? queue.resumePendingBytes()
                                    : DestinationQueueMetadata.defaultResumePendingBytes(maxPendingBytes);
                            PathFinder pathFinder = PathFinder.getDefault(maxPendingBytes, resumePendingBytes);
                            Gateway gateway = Gateway.of(pathFinder);
                            Dispatcher dispatcher = new FanoutDispatcher(
                                    dispatchExporter,
                                    pathFinder,
                                    maxMessageBlockSize,
                                    maxMessageBlockBytes
                            );
                            dispatchers.add(dispatcher);
                            DispatcherQueueManagers.register(managedServer.name(), DispatcherQueueManager.of(pathFinder));
                            Settings.HeapFlowControlSettings heap = flowControl.heap();
                            if (flowControl.enabled() && heap.enabled()) {
                                MemoryPressureDamper damper = new MemoryPressureDamper(
                                        new FlowControlConfiguration(
                                                heap.highWatermark(),
                                                heap.lowWatermark()
                                        )
                                );
                                gateway.chainHandler(chain -> chain.addFirst(
                                        new FlowControlDispatchChainHandler(damper)
                                ));
                            }
                            return gateway;
                        }
                );
                gateways.add(installed);
                log.info("Fanout launcher started fanout server = {}", managedServer.name());
            }
        } catch (RuntimeException e) {
            gateways.forEach(DispatchRuntimeLauncher::closeQuietly);
            dispatchers.forEach(DispatchRuntimeLauncher::closeQuietly);
            throw e;
        }

        List<AutoCloseable> resources = new ArrayList<>(gateways);
        resources.addAll(dispatchers);
        return resources;
    }

    private static @Nullable ManagedServerFanoutAdapter findAdapter(
            final String protocol,
            final String transport,
            final Map<String, String> protocolOptions,
            final ManagedServer managedServer
    ) {
        for (ManagedServerFanoutAdapter adapter : ManagedServerFanoutAdapter.load()) {
            if (adapter.supports(protocol, transport, protocolOptions, managedServer)) {
                return adapter;
            }
        }

        return null;
    }

    /** Dispatch runs on virtual threads only; the option remains so existing configurations still load. */
    private static void checkFanoutMode(final Map<String, String> protocolOptions) {
        String raw = FANOUT_MODE.get(protocolOptions, FANOUT_MODE_VIRTUAL);
        if (!FANOUT_MODE_VIRTUAL.equals(raw.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "Unsupported " + FANOUT_MODE.name() + "=" + raw + ". Only \"" + FANOUT_MODE_VIRTUAL + "\" is supported");
        }
    }

    private static void closeQuietly(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception e) {
            log.warn("Failed to close fanout resource", e);
        }
    }
}
