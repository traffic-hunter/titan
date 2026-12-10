package org.traffichunter.titan.core.util.management;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;
import org.junit.jupiter.api.Test;

class MbeansTest {

    private final MBeanServer server = MBeanServerFactory.newMBeanServer();
    private final ObjectName name = Mbeans.objectName("org.traffichunter.titan:type=Test");

    @Test
    void register_keeps_the_first_mbean_under_a_name() throws Exception {
        Mbeans.register(server, name, () -> 1L, TestMbean.class);
        Mbeans.register(server, name, () -> 2L, TestMbean.class);

        assertThat(server.getAttribute(name, "Value")).isEqualTo(1L);
    }

    @Test
    void unregister_ignores_a_name_that_is_not_registered() {
        Mbeans.register(server, name, () -> 1L, TestMbean.class);

        Mbeans.unregister(server, name);

        assertThat(server.isRegistered(name)).isFalse();
        assertThatCode(() -> Mbeans.unregister(server, name)).doesNotThrowAnyException();
    }

    @Test
    void invalid_name_is_rejected_with_the_name_in_the_message() {
        assertThatThrownBy(() -> Mbeans.objectName("no-domain"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-domain");
    }

    public interface TestMbean {

        long getValue();
    }
}
