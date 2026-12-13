package org.traffichunter.titan.bootstrap.dispatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.bootstrap.spi.ConfiguredServer;
import org.traffichunter.titan.bootstrap.stomp.StompManagedServer;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.transport.stomp.StompServer;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.dispatch.DispatcherQueue;
import org.traffichunter.titan.dispatch.DispatcherQueueManager;
import org.traffichunter.titan.dispatch.DispatcherQueueManagers;

class DispatchRuntimeLauncherTest {

    @Test
    void fanout_launcher_registers_a_queue_manager_under_the_server_name() {
        StompServer server = StompServer.open(EventLoopGroups.singleGroup(), StompServerOption.builder().build());
        ServerSettings settings = new ServerSettings(
                ServerSettings.Transport.TCP, "localhost", 61613, 1, null, null, null, null);

        try {
            new DispatchRuntimeLauncher().start(
                    new Settings(settings, null, null),
                    List.of(new ConfiguredServer(settings, new StompManagedServer(server, settings)))
            );

            DispatcherQueueManager manager = DispatcherQueueManagers.get("tcp");
            assertThat(manager).isNotNull();
            Destination destination = Destination.create("/queue/launcher-managed");
            DispatcherQueue queue = manager.createQueue("default", destination, 1024);
            assertThat(queue.route()).isEqualTo(destination);
            assertThat(manager.deleteQueue("default", destination, true).isDeleted()).isTrue();
        } finally {
            DispatcherQueueManagers.unregister("tcp");
            // Never started, but it still holds selectors and a server socket.
            server.shutdown(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void fanout_launcher_returns_the_gateway_before_the_dispatcher() throws Exception {
        StompServer server = StompServer.open(EventLoopGroups.singleGroup(), StompServerOption.builder().build());
        ServerSettings settings = new ServerSettings(
                ServerSettings.Transport.TCP, "localhost", 61613, 1, null, null, null, null);
        Destination afterGateway = Destination.create("/queue/shutdown-order/after-gateway");
        Destination afterDispatcher = Destination.create("/queue/shutdown-order/after-dispatcher");

        List<AutoCloseable> resources = new DispatchRuntimeLauncher().start(
                new Settings(settings, null, null),
                List.of(new ConfiguredServer(settings, new StompManagedServer(server, settings)))
        );
        DispatcherQueueManager manager = DispatcherQueueManagers.get("tcp");
        assertThat(manager).isNotNull();
        assertThat(resources).hasSize(2);

        try {
            // Titan closes them in list order, so delivery keeps running until the gateway is shut.
            resources.get(0).close();
            assertThat(startsDelivery(manager, afterGateway)).isTrue();
            resources.get(1).close();
            assertThat(startsDelivery(manager, afterDispatcher)).isFalse();
        } finally {
            manager.deleteQueue("default", afterGateway, true);
            manager.deleteQueue("default", afterDispatcher, true);
            DispatcherQueueManagers.unregister("tcp");
            server.shutdown(5, TimeUnit.SECONDS);
        }
    }

    /** A new queue starts its consumer on creation, which a closed dispatcher refuses. */
    private static boolean startsDelivery(DispatcherQueueManager manager, Destination destination) {
        try {
            manager.createQueue("default", destination, 1024);
            return true;
        } catch (IllegalStateException closed) {
            return false;
        }
    }
}
