package org.traffichunter.titan.bootstrap.dispatch;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.bootstrap.GlobalShutdownHook;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.bootstrap.spi.ConfiguredServer;
import org.traffichunter.titan.bootstrap.spi.ManagedServer;
import org.traffichunter.titan.bootstrap.spi.RuntimeLauncher;
import org.traffichunter.titan.core.resilience.flowcontrol.FlowControlConfiguration;
import org.traffichunter.titan.core.resilience.flowcontrol.MemoryPressureDamper;
import org.traffichunter.titan.dispatch.Dispatcher;
import org.traffichunter.titan.dispatch.DispatcherQueueManager;
import org.traffichunter.titan.dispatch.DispatcherQueueManagers;
import org.traffichunter.titan.dispatch.FanoutDispatcher;
import org.traffichunter.titan.dispatch.FlowControlDispatchChainHandler;
import org.traffichunter.titan.dispatch.Gateway;
import org.traffichunter.titan.dispatch.PathFinder;
import org.traffichunter.titan.dispatch.StompSendToFanoutHandler;

/**
 * Runtime launcher that installs fanout into managed STOMP servers.
 *
 * <p>{@link java.util.ServiceLoader} finds this class as a {@link RuntimeLauncher}. Before the STOMP server
 * starts, the launcher builds a gateway and a dispatcher on one path finder. A {@link ManagedServerFanoutAdapter} connects them to the server's STOMP
 * connections and registers {@link StompSendToFanoutHandler} as the SEND handler.</p>
 *
 * <pre>{@code
 * Titan bootstrap
 *      |
 *      v
 * Managed STOMP server, created but not started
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

    /** Closes before the servers stop, so dispatch can still reach open connections. */
    @Override
    public int getOrder() {
        return GlobalShutdownHook.DISPATCH_ORDER;
    }

    /**
     * Connects every STOMP server that has a fanout adapter. Returns all gateways, then all
     * dispatchers, so admission stops everywhere before delivery stops.
     */
    // The gateways move into the returned list, which the caller closes.
    @Override
    @SuppressWarnings("resourceleak")
    public List<AutoCloseable> start(final Settings settings, final List<ConfiguredServer> servers) {
        List<AutoCloseable> gateways = new ArrayList<>();
        List<AutoCloseable> dispatchers = new ArrayList<>();
        try {
            for (ConfiguredServer server : servers) {
                ServerSettings.StompSettings stomp = server.settings().stomp();
                int maxMessageBlockSize = stomp.maxMessageBlockSize();
                int maxMessageBlockBytes = stomp.maxMessageBlockBytes();

                ManagedServer managedServer = server.server();
                ManagedServerFanoutAdapter adapter = findAdapter(managedServer);
                if (adapter == null) {
                    continue;
                }

                Gateway installed = adapter.apply(
                        managedServer,
                        dispatchExporter -> {
                            Settings.FlowControlSettings flowControl = settings.flowControl();
                            Settings.QueueFlowControlSettings queue = flowControl.queue();
                            PathFinder pathFinder = queue.enabled()
                                    ? PathFinder.getDefault(queue.maxPendingBytes(), queue.resumePendingBytes())
                                    : PathFinder.getDefault();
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
                            if (heap.enabled()) {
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

    private static @Nullable ManagedServerFanoutAdapter findAdapter(final ManagedServer managedServer) {
        for (ManagedServerFanoutAdapter adapter : ManagedServerFanoutAdapter.load()) {
            if (adapter.supports(managedServer)) {
                return adapter;
            }
        }

        return null;
    }

    private static void closeQuietly(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception e) {
            log.warn("Failed to close fanout resource", e);
        }
    }
}
