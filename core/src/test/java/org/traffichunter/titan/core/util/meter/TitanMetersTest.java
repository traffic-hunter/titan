package org.traffichunter.titan.core.util.meter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.management.ManagementFactory;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import javax.management.ObjectName;
import org.junit.jupiter.api.Test;

class TitanMetersTest {

    private final TitanMeters meters = new TitanMeters();

    @Test
    void meters_keep_their_values_and_registration_order() {
        Counter received = meters.counter("titan.message.received", "{message}", "Received", Map.of());
        UpDownCounter sessions = meters.upDownCounter("titan.stomp.sessions", "{session}", "Sessions", Map.of());
        AtomicLong queues = new AtomicLong(3);
        meters.gauge("titan.queue.count", "{queue}", "Queues", Map.of(), queues::get);

        received.increment();
        received.add(4);
        sessions.add(3);
        sessions.decrement();
        queues.set(7);

        assertThat(meters.meters())
                .extracting(Meter::id, Meter::value)
                .containsExactly(
                        tuple("titan.message.received", 5L),
                        tuple("titan.stomp.sessions", 2L),
                        tuple("titan.queue.count", 7L)
                );
    }

    @Test
    void id_lists_attributes_in_key_order() {
        Counter refused = meters.counter("titan.message.refused", "{message}", "Refused",
                Map.of("reason", "full", "group", "default"));

        assertThat(refused.id()).isEqualTo("titan.message.refused{group=default,reason=full}");
    }

    @Test
    void meters_sharing_a_name_differ_by_attributes() {
        meters.counter("titan.message.refused", "{message}", "Refused", Map.of("reason", "full"));
        meters.counter("titan.message.refused", "{message}", "Refused", Map.of("reason", "paused"));

        assertThatThrownBy(() -> meters.counter("titan.message.refused", "{message}", "Refused",
                Map.of("reason", "full")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("titan.message.refused{reason=full}");
    }

    @Test
    void a_name_keeps_one_kind_and_unit() {
        meters.counter("titan.message.refused", "{message}", "Refused", Map.of("reason", "full"));

        assertThatThrownBy(() -> meters.upDownCounter("titan.message.refused", "{message}", "Refused",
                Map.of("reason", "paused")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> meters.counter("titan.message.refused", "By", "Refused",
                Map.of("reason", "paused")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void counter_rejects_a_negative_amount() {
        Counter counter = meters.counter("titan.message.received", "{message}", "Received", Map.of());

        assertThatThrownBy(() -> counter.add(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(counter.value()).isZero();
    }

    @Test
    void global_meters_are_one_mbean_on_the_platform_server() throws Exception {
        Counter counter = TitanMeters.global().counter("titan.test.global", "{test}", "Test", Map.of());
        counter.add(2);

        Object value = ManagementFactory.getPlatformMBeanServer()
                .getAttribute(new ObjectName(TitanMeters.OBJECT_NAME), "titan.test.global");

        assertThat(value).isEqualTo(2L);
    }
}
