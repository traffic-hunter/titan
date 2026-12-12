package org.traffichunter.titan.core.util.meter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Map;
import javax.management.Attribute;
import javax.management.AttributeNotFoundException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.util.management.Mbeans;

class TitanMetersMbeanTest {

    private final TitanMeters meters = new TitanMeters();
    private final MBeanServer server = MBeanServerFactory.newMBeanServer();
    private final ObjectName name = Mbeans.objectName(TitanMeters.OBJECT_NAME);

    @Test
    void attributes_are_meter_ids_and_include_meters_added_later() throws Exception {
        Mbeans.register(server, name, new TitanMetersMbean(meters));
        meters.counter("titan.message.refused", "{message}", "Refused", Map.of("reason", "full")).add(3);

        assertThat(server.getMBeanInfo(name).getAttributes())
                .extracting(MBeanAttributeInfo::getName, MBeanAttributeInfo::getType)
                .containsExactly(tuple("titan.message.refused{reason=full}", "long"));
        assertThat(server.getAttribute(name, "titan.message.refused{reason=full}")).isEqualTo(3L);
    }

    @Test
    void unknown_attributes_are_not_found_and_meters_are_read_only() throws Exception {
        Mbeans.register(server, name, new TitanMetersMbean(meters));
        meters.counter("titan.message.received", "{message}", "Received", Map.of());

        assertThatThrownBy(() -> server.getAttribute(name, "titan.unknown"))
                .isInstanceOf(AttributeNotFoundException.class);
        assertThatThrownBy(() -> server.setAttribute(name, new Attribute("titan.message.received", 1L)))
                .isInstanceOf(AttributeNotFoundException.class);
        assertThat(server.getAttributes(name, new String[] {"titan.message.received", "titan.unknown"}).asList())
                .extracting(Attribute::getName)
                .containsExactly("titan.message.received");
    }
}
