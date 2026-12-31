package org.traffichunter.titan.core.codec.stomp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.stomp.StompClientChannel;
import org.traffichunter.titan.core.channel.stomp.StompConnectionMetrics;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * @author yun
 */
class StompServerSubscriptionsTest {

    private final Destination destination = Destination.create("/topic/price");
    private final Destination news = Destination.create("/topic/news");

    @Test
    void find_by_destination_filters_by_group() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription market = subscription("market", "session-1", "sub-1");
        StompServerSubscription notification = subscription("notification", "session-2", "sub-2");
        StompServerSubscription plain = subscription(null, "session-3", "sub-3");
        subscriptions.register(market);
        subscriptions.register(notification);
        subscriptions.register(plain);

        assertThat(subscriptions.findByDestination("market", destination)).containsExactly(market);
        assertThat(subscriptions.findByDestination("notification", destination)).containsExactly(notification);
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(plain);
        assertThat(subscriptions.findByDestination("unknown", destination)).isEmpty();
    }

    @Test
    void a_pattern_gets_the_destinations_it_matches_in_its_group() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription one = subscription(null, Destination.create("/topic/*"), "session-1", "sub-1");
        StompServerSubscription market = subscription("market", Destination.create("/**"), "session-2", "sub-1");
        subscriptions.register(one);
        subscriptions.register(market);

        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(one);
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, Destination.create("/topic"))).isEmpty();
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, Destination.create("/topic/price/kr")))
                .isEmpty();
        assertThat(subscriptions.findByDestination("market", destination)).containsExactly(market);
        assertThat(subscriptions.findByDestination("unknown", destination)).isEmpty();
    }

    @Test
    void overlapping_subscriptions_of_one_session_are_each_found_once() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription exact = subscription(null, "session-1", "sub-1");
        StompServerSubscription one = subscription(null, Destination.create("/topic/*"), "session-1", "sub-2");
        StompServerSubscription many = subscription(null, Destination.create("/**"), "session-1", "sub-3");
        subscriptions.register(exact);
        subscriptions.register(one);
        subscriptions.register(many);

        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination))
                .containsExactlyInAnyOrder(exact, one, many);
        assertThat(subscriptions.size()).isEqualTo(3);
    }

    @Test
    void a_pattern_is_matched_until_its_last_subscription_is_gone() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        Destination pattern = Destination.create("/topic/*");
        StompServerSubscription first = subscription(null, pattern, "session-1", "sub-1");
        StompServerSubscription second = subscription(null, pattern, "session-2", "sub-1");
        subscriptions.register(first);
        subscriptions.register(second);

        subscriptions.unregister(first.getConnection(), "sub-1");
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(second);

        subscriptions.unregisterAll(second.getConnection());
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).isEmpty();

        subscriptions.register(first);
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(first);
    }

    @Test
    void find_destinations_returns_the_subscribed_ones_of_the_group_until_they_are_gone() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        Destination pattern = Destination.create("/topic/*");
        Destination market = Destination.create("/topic/market");
        StompServerSubscription first = subscription(null, "session-1", "sub-1");
        StompServerSubscription second = subscription(null, "session-2", "sub-1");
        subscriptions.register(first);
        subscriptions.register(second);
        subscriptions.register(subscription("market", market, "session-1", "sub-2"));
        subscriptions.register(subscription(null, pattern, "session-1", "sub-3"));

        assertThat(subscriptions.findDestinations(DestinationGroups.DEFAULT, pattern)).containsExactly(destination);
        assertThat(subscriptions.findDestinations("market", pattern)).containsExactly(market);

        subscriptions.unregister(first.getConnection(), "sub-1");
        assertThat(subscriptions.findDestinations(DestinationGroups.DEFAULT, pattern)).containsExactly(destination);

        subscriptions.unregisterAll(second.getConnection());
        assertThat(subscriptions.findDestinations(DestinationGroups.DEFAULT, pattern)).isEmpty();
    }

    @Test
    void a_pattern_stays_matched_while_other_sessions_come_and_go() throws Exception {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        Destination pattern = Destination.create("/topic/*");

        // Each session empties and refills the same route, which must leave it matched at the end.
        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            List<Future<?>> sessions = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                StompServerSubscription subscription = subscription(null, pattern, "session-" + i, "sub-1");
                sessions.add(executor.submit(() -> {
                    for (int round = 0; round < 5_000; round++) {
                        subscriptions.register(subscription);
                        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination))
                                .contains(subscription);
                        subscriptions.unregisterAll(subscription.getConnection());
                    }
                    subscriptions.register(subscription);
                }));
            }
            for (Future<?> session : sessions) {
                session.get(30, TimeUnit.SECONDS);
            }
        }

        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).hasSize(4);
    }

    @Test
    void same_subscription_id_is_allowed_in_different_sessions() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription first = subscription(null, "session-1", "sub-1");
        StompServerSubscription second = subscription(null, "session-2", "sub-1");

        assertThat(subscriptions.register(first)).isTrue();
        assertThat(subscriptions.register(second)).isTrue();
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination))
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    void session_cannot_reuse_a_subscription_id_on_another_destination() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription price = subscription(null, "session-1", "sub-1");
        StompServerSubscription duplicate = subscription(null, news, "session-1", "sub-1");

        assertThat(subscriptions.register(price)).isTrue();
        assertThat(subscriptions.register(duplicate)).isFalse();
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, news)).isEmpty();
        assertThat(subscriptions.size()).isEqualTo(1);
    }

    @Test
    void unregister_removes_only_that_subscription() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription first = subscription(null, "session-1", "sub-1");
        StompServerSubscription second = subscription(null, "session-2", "sub-1");
        subscriptions.register(first);
        subscriptions.register(second);

        assertThat(subscriptions.unregister(first.getConnection(), "sub-1")).isSameAs(first);
        assertThat(subscriptions.unregister(first.getConnection(), "sub-1")).isNull();
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(second);
        assertThat(subscriptions.size()).isEqualTo(1);
    }

    @Test
    void unregister_all_removes_the_session_from_every_destination() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription price = subscription(null, "session-1", "sub-1");
        StompServerSubscription newsOfSameSession = subscription(null, news, "session-1", "sub-2");
        StompServerSubscription other = subscription(null, "session-2", "sub-1");
        subscriptions.register(price);
        subscriptions.register(newsOfSameSession);
        subscriptions.register(other);

        assertThat(subscriptions.unregisterAll(price.getConnection())).isTrue();
        assertThat(subscriptions.unregisterAll(price.getConnection())).isFalse();
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, destination)).containsExactly(other);
        assertThat(subscriptions.findByDestination(DestinationGroups.DEFAULT, news)).isEmpty();
        assertThat(subscriptions.size()).isEqualTo(1);
    }

    @Test
    void count_tracks_subscriptions_per_session() {
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        StompServerSubscription price = subscription(null, "session-1", "sub-1");
        StompServerSubscription newsOfSameSession = subscription(null, news, "session-1", "sub-2");
        StompServerSubscription other = subscription(null, "session-2", "sub-1");
        subscriptions.register(price);
        subscriptions.register(newsOfSameSession);
        subscriptions.register(other);
        subscriptions.register(subscription(null, news, "session-1", "sub-1"));

        assertThat(subscriptions.count(price.getConnection())).isEqualTo(2);
        assertThat(subscriptions.count(other.getConnection())).isEqualTo(1);

        subscriptions.unregister(price.getConnection(), "sub-1");
        subscriptions.unregister(price.getConnection(), "sub-1");
        assertThat(subscriptions.count(price.getConnection())).isEqualTo(1);

        subscriptions.unregisterAll(price.getConnection());
        assertThat(subscriptions.count(price.getConnection())).isZero();
        assertThat(subscriptions.count(other.getConnection())).isEqualTo(1);
    }

    @Test
    void metrics_count_every_subscription_once() {
        Meters meters = new Meters();
        StompConnectionMetrics metrics = new StompConnectionMetrics(meters);
        StompServerSubscriptions subscriptions = new StompServerSubscriptions(metrics);
        StompServerSubscription price = subscription(null, "session-1", "sub-1");
        subscriptions.register(price);
        subscriptions.register(subscription(null, news, "session-1", "sub-2"));
        subscriptions.register(subscription(null, news, "session-1", "sub-3"));
        subscriptions.register(subscription(null, "session-2", "sub-1"));
        subscriptions.register(subscription(null, news, "session-1", "sub-1"));
        assertThat(value(meters, "titan.subscription.count")).isEqualTo(4);

        subscriptions.unregister(price.getConnection(), "sub-1");
        subscriptions.unregister(price.getConnection(), "sub-1");
        assertThat(value(meters, "titan.subscription.count")).isEqualTo(3);

        subscriptions.unregisterAll(price.getConnection());
        subscriptions.unregisterAll(price.getConnection());
        assertThat(value(meters, "titan.subscription.count")).isEqualTo(1);
    }

    @Test
    void subscription_without_group_is_in_default_group() {
        StompServerSubscription subscription = subscription(null, "session-1", "sub-1");

        assertThat(subscription.getGroup()).isEqualTo(DestinationGroups.DEFAULT);
    }

    private StompServerSubscription subscription(String group, String session, String id) {
        return subscription(group, destination, session, id);
    }

    private StompServerSubscription subscription(String group, Destination destination, String session, String id) {
        StompClientChannel connection = mock(StompClientChannel.class);
        when(connection.session()).thenReturn(session);
        return StompServerSubscription.builder()
                .group(group)
                .destination(destination)
                .id(id)
                .ackMode(StompFrame.AckMode.AUTO)
                .connection(connection)
                .build();
    }

    private static long value(Meters meters, String id) {
        return meters.meters().stream()
                .filter(meter -> meter.id().equals(id))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
