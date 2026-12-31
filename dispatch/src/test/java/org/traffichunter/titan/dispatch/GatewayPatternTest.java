package org.traffichunter.titan.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.message.DispatchRejectException;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.message.Message;
import org.traffichunter.titan.core.util.Destination;

/**
 * Covers a message to a pattern. No dispatcher runs, so what was routed stays in the queues.
 *
 * @author yun
 */
class GatewayPatternTest {

    private static final Destination KR = Destination.create("/orders/kr");
    private static final Destination US = Destination.create("/orders/us");
    private static final Destination PATTERN = Destination.create("/orders/*");

    private final DestinationGroupRegistry registry = new DestinationGroupRegistry();
    private final Gateway gateway = Gateway.of(registry);

    @AfterEach
    void tearDown() {
        gateway.close();
        registry.groups().forEach(group -> group.searchAll(Destination.create("/**")).forEach(registry::remove));
    }

    @Test
    void a_message_to_a_pattern_enters_every_queue_it_matches() {
        DispatcherQueue kr = registry.getOrPut(KR);
        DispatcherQueue us = registry.getOrPut(US);
        DispatcherQueue deeper = registry.getOrPut(Destination.create("/orders/kr/seoul"));

        gateway.sparkDispatch(message("default")).join();

        assertThat(kr.snapshot()).singleElement().extracting(Message::getDestination).isEqualTo(KR);
        assertThat(us.snapshot()).singleElement().extracting(Message::getDestination).isEqualTo(US);
        assertThat(deeper.size()).isZero();
        assertThat(registry.get(PATTERN)).isNull();
    }

    @Test
    void a_subscribed_destination_gets_a_queue_and_a_shared_one_gets_the_message_once() {
        DispatcherQueue kr = registry.getOrPut(KR);

        gateway.sparkDispatch(message("default"), List.of(KR, US)).join();

        assertThat(kr.size()).isEqualTo(1);
        assertThat(registry.getOrPut(US).size()).isEqualTo(1);
    }

    @Test
    void a_pattern_stays_in_its_group() {
        DispatcherQueue other = registry.getOrPut(KR);
        DispatcherQueue market = registry.getOrPut("market", KR);

        gateway.sparkDispatch(message("market")).join();

        assertThat(market.size()).isEqualTo(1);
        assertThat(other.size()).isZero();
    }

    @Test
    void a_message_no_destination_matches_is_dropped() {
        gateway.sparkDispatch(message("unknown")).join();

        assertThat(registry.containsGroup("unknown")).isFalse();
    }

    @Test
    void the_handler_chain_runs_for_each_destination() {
        registry.getOrPut(KR);
        registry.getOrPut(US);
        List<Destination> seen = new ArrayList<>();
        gateway.chainHandler(chain -> chain.add((context, next) -> {
            seen.add(context.getMessage().getDestination());
            return next.next(context);
        }));

        gateway.sparkDispatch(message("default")).join();

        assertThat(seen).containsExactlyInAnyOrder(KR, US);
    }

    @Test
    void one_accepting_queue_is_enough() {
        DispatcherQueue paused = registry.getOrPut(KR);
        DispatcherQueue open = registry.getOrPut(US);
        paused.pause();

        gateway.sparkDispatch(message("default")).join();

        assertThat(paused.size()).isZero();
        assertThat(open.size()).isEqualTo(1);
    }

    @Test
    void the_message_is_refused_when_every_queue_refuses_it() {
        registry.getOrPut(KR).pause();
        registry.getOrPut(US).pause();

        CompletableFuture<@Nullable Void> result = gateway.sparkDispatch(message("default"));

        assertThatThrownBy(result::join)
                .cause()
                .isInstanceOfSatisfying(DispatchRejectException.class,
                        rejected -> assertThat(rejected.result()).isEqualTo(DispatchResult.PAUSED));
    }

    @Test
    void subscribed_destinations_are_only_taken_for_a_pattern() {
        Message exact = message("default").withDestination(KR);

        assertThatThrownBy(() -> gateway.sparkDispatch(exact, List.of(US)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(KR.path());
    }

    private static Message message(String group) {
        return Message.builder()
                .group(group)
                .destination(PATTERN)
                .createdAt(Instant.now())
                .producerId("test")
                .body(new byte[]{1, 2, 3})
                .build();
    }
}
