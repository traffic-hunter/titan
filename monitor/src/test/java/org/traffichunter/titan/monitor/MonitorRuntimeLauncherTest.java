package org.traffichunter.titan.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.spi.RuntimeLauncher;

class MonitorRuntimeLauncherTest {

    @Test
    void runtime_launcher_is_discoverable_by_service_loader() {
        List<RuntimeLauncher> launchers = RuntimeLauncher.load();

        assertThat(launchers)
                .anySatisfy(launcher -> assertThat(launcher).isInstanceOf(MonitorRuntimeLauncher.class));
    }

    @Test
    void runtime_launcher_stays_idle_when_monitor_is_disabled() {
        MonitorRuntimeLauncher launcher = new MonitorRuntimeLauncher();
        ServerSettings server = new ServerSettings(
                ServerSettings.Transport.TCP, null, 61613, 1, null, null, null, null);
        Settings settings = new Settings(server, Settings.MonitorSettings.disabled(), null);

        assertThat(launcher.start(settings, List.of())).isEmpty();
    }
}
