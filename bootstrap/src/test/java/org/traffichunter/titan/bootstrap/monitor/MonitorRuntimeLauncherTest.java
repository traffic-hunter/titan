package org.traffichunter.titan.bootstrap.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.bootstrap.spi.RuntimeLauncher;

class MonitorRuntimeLauncherTest {

    private static final ServerSettings SERVER =
            new ServerSettings(ServerSettings.Transport.TCP, null, 61613, 1, null, null, null, null);

    @Test
    void runtime_launcher_is_discoverable_by_service_loader() {
        List<RuntimeLauncher> launchers = RuntimeLauncher.load();

        assertThat(launchers)
                .anySatisfy(launcher -> assertThat(launcher).isInstanceOf(MonitorRuntimeLauncher.class));
    }

    @Test
    void runtime_launcher_stays_idle_when_monitor_and_otel_are_disabled() {
        Settings settings = new Settings(SERVER, Settings.MonitorSettings.disabled(), null);

        assertThat(new MonitorRuntimeLauncher().start(settings, List.of())).isEmpty();
    }
}
