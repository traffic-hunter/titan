package org.traffichunter.titan.core.util.concurrent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.ThreadFactory;
import org.junit.jupiter.api.Test;

class TitanThreadFactoryTest {

    @Test
    void platform_threads_are_numbered_from_zero() {
        ThreadFactory factory = TitanThreadFactory.platform("titan-retry");

        Thread first = factory.newThread(() -> { });
        Thread second = factory.newThread(() -> { });

        assertThat(first.getName()).isEqualTo("titan-retry-0");
        assertThat(second.getName()).isEqualTo("titan-retry-1");
        assertThat(first.isVirtual()).isFalse();
    }

    @Test
    void virtual_threads_are_numbered_from_zero() {
        ThreadFactory factory = TitanThreadFactory.virtual("titan-fanout");

        Thread first = factory.newThread(() -> { });
        Thread second = factory.newThread(() -> { });

        assertThat(first.getName()).isEqualTo("titan-fanout-0");
        assertThat(second.getName()).isEqualTo("titan-fanout-1");
        assertThat(first.isVirtual()).isTrue();
    }

    @Test
    void threads_get_their_own_uncaught_exception_handler() {
        Thread thread = TitanThreadFactory.platform("titan-test").newThread(() -> { });

        // Without a handler of its own, a thread reports its ThreadGroup here.
        assertThat(thread.getUncaughtExceptionHandler()).isNotInstanceOf(ThreadGroup.class);
    }

    @Test
    void each_factory_counts_on_its_own() {
        TitanThreadFactory.platform("titan-a").newThread(() -> { });

        assertThat(TitanThreadFactory.platform("titan-a").newThread(() -> { }).getName())
                .isEqualTo("titan-a-0");
    }
}
