package org.traffichunter.titan.smoke.springframework.smoke.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.converter.SmartMessageConverter;
import org.springframework.messaging.support.MessageBuilder;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.springframework.stomp.core.TitanClientManager;
import org.traffichunter.titan.springframework.stomp.core.TitanTemplate;
import org.traffichunter.titan.springframework.stomp.listener.TitanListenerEndpointRegistry;

public abstract class AbstractTitanSmokeLocalTest {

    private static final String PAYLOAD = "smoke-message";

    @Autowired
    private TitanTemplate titanTemplate;

    @Autowired
    private TitanClientManager clientManager;

    @Autowired
    private TitanClient titanClient;

    @Autowired
    private SmokeListener smokeListener;

    @Autowired
    private TitanListenerEndpointRegistry listenerRegistry;

    @Autowired
    private SmartMessageConverter titanMessageConverter;

    protected abstract String clientName();

    @Test
    void configured_client_matches_smoke_client() throws Exception {
        assertThat(titanClient.name()).isEqualTo(clientName());
        assertThat(clientManager.connection()).isNotNull();
    }

    @Test
    void sync_subscribe_and_send_smoke() throws Exception {
        String destination = destination("sync");
        BlockingQueue<String> received = subscribeReceivingEventually(destination);
        sendEventually(destination, PAYLOAD);
        assertReceived(received, PAYLOAD);
    }

    @RepeatedTest(5)
    void subscribe_send_receive_contract_is_stable() throws Exception {
        String destination = destination("stable");
        String payload = PAYLOAD + "-stable-" + UUID.randomUUID();

        BlockingQueue<String> received = subscribeReceivingEventually(destination);
        sendEventually(destination, payload);
        assertReceived(received, payload);
    }

    @Test
    void sync_send_bytes_smoke() throws Exception {
        String destination = destination("bytes");
        byte[] payload = PAYLOAD.getBytes();

        BlockingQueue<String> received = subscribeReceivingEventually(destination);

        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(titanTemplate.send(destination, payload)).isNotNull());
        assertReceived(received, PAYLOAD);
    }

    @Test
    void repeated_send_smoke() throws Exception {
        String destination = destination("repeat");
        BlockingQueue<String> received = subscribeReceivingEventually(destination);

        sendEventually(destination, PAYLOAD + "-1");
        sendEventually(destination, PAYLOAD + "-2");
        assertReceived(received, PAYLOAD + "-1");
        assertReceived(received, PAYLOAD + "-2");
    }

    @Test
    void subscribe_multiple_destinations_smoke() throws Exception {
        String destinationA = destination("multi-a");
        String destinationB = destination("multi-b");

        BlockingQueue<String> receivedA = subscribeReceivingEventually(destinationA);
        BlockingQueue<String> receivedB = subscribeReceivingEventually(destinationB);

        sendEventually(destinationA, PAYLOAD + "-a");
        sendEventually(destinationB, PAYLOAD + "-b");
        assertReceived(receivedA, PAYLOAD + "-a");
        assertReceived(receivedB, PAYLOAD + "-b");
    }

    @Test
    void unsubscribe_and_resubscribe_smoke() throws Exception {
        String destination = destination("unsubscribe");

        // Unsubscribing takes the identifier the subscribe handed back. A destination is not one:
        // subscribing to it twice gives two subscriptions with two identifiers.
        Subscribed first = subscribeEventually(destination);
        unsubscribeEventually(first.id());
        BlockingQueue<String> received = subscribeReceivingEventually(destination);
        sendEventually(destination, PAYLOAD + "-after-unsubscribe");
        assertReceived(received, PAYLOAD + "-after-unsubscribe");
    }

    @Test
    void byte_buffer_send_smoke() throws Exception {
        String destination = destination("byte-buffer");
        BlockingQueue<String> received = subscribeReceivingEventually(destination);

        ByteBuffer wrapped = ByteBuffer.wrap((PAYLOAD + "-wrapped").getBytes(StandardCharsets.UTF_8));
        ByteBuffer direct = ByteBuffer.allocateDirect((PAYLOAD + "-direct").getBytes(StandardCharsets.UTF_8).length);
        direct.put((PAYLOAD + "-direct").getBytes(StandardCharsets.UTF_8));
        direct.flip();

        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(titanTemplate.send(destination, wrapped)).isNotNull());

        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(titanTemplate.send(destination, direct)).isNotNull());
        assertReceived(received, PAYLOAD + "-wrapped");
        assertReceived(received, PAYLOAD + "-direct");
    }

    @Test
    void titan_listener_receives_message_smoke() {
        String payload = PAYLOAD + "-listener";

        smokeListener.clear();
        awaitListenerReady();
        sendEventually(SmokeListener.DESTINATION, payload);

        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(smokeListener.received()).contains(payload));
    }

    @Test
    void titan_listener_receives_converted_object_smoke() {
        SmokeListener.Order order = new SmokeListener.Order(42, "book");

        smokeListener.clear();
        awaitListenerReady();

        // Sent until it arrives, since the order listener may subscribe after the probe listener.
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    titanTemplate.convertAndSend(SmokeListener.ORDER_DESTINATION, order);
                    assertThat(smokeListener.orders()).contains(order);
                });
    }

    @Test
    void titan_listener_on_a_pattern_receives_message_smoke() {
        smokeListener.clear();

        // Sent until it arrives, since the listener may subscribe after the first SEND.
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(200))
                .ignoreExceptions()
                .untilAsserted(() -> {
                    titanTemplate.send("/queue/smoke-local/pattern/a", PAYLOAD + "-a");
                    titanTemplate.send("/queue/smoke-local/pattern/b", PAYLOAD + "-b");
                    assertThat(smokeListener.matched()).contains(PAYLOAD + "-a", PAYLOAD + "-b");
                });
    }

    @Test
    void converted_object_reaches_a_plain_subscriber_with_its_content_type_smoke() throws Exception {
        String destination = destination("content-type");
        BlockingQueue<StompFrames> received = new LinkedBlockingQueue<>();
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(clientManager.connection()
                        .subscribe(destination, received::add)
                        .get(clientManager.connectTimeoutMillis(), TimeUnit.MILLISECONDS)).isNotNull());
        SmokeListener.Order order = new SmokeListener.Order(7, "pen");

        // Sent until it arrives, since the subscription may reach the server after the SEND.
        StompFrames frame = Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(200))
                .until(() -> {
                    titanTemplate.convertAndSend(destination, order);
                    return received.poll(100, TimeUnit.MILLISECONDS);
                }, Objects::nonNull);

        String contentType = frame.getHeader(Elements.CONTENT_TYPE);
        assertThat(contentType).startsWith("application/json");
        Message<byte[]> message = MessageBuilder.withPayload(frame.body())
                .setHeader(MessageHeaders.CONTENT_TYPE, contentType)
                .build();
        assertThat(titanMessageConverter.fromMessage(message, SmokeListener.Order.class)).isEqualTo(order);
    }

    @Test
    void invalid_destination_should_fail_fast() {
        assertThatThrownBy(() -> titanTemplate.subscribe("/queue/smoke local/invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid routing key");
    }

    private static String destination(String suffix) {
        return "/queue/smoke-local/" + suffix + "/" + UUID.randomUUID();
    }

    private BlockingQueue<String> subscribeReceivingEventually(String destination) {
        return subscribeEventually(destination).received();
    }

    private Subscribed subscribeEventually(String destination) {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        AtomicReference<String> subscriptionId = new AtomicReference<>();
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> {
                    subscriptionId.set(clientManager.connection()
                            .subscribe(destination, frame -> received.add(body(frame)))
                            .get(clientManager.connectTimeoutMillis(), TimeUnit.MILLISECONDS));
                    assertThat(subscriptionId.get()).isNotNull();
                });
        String probe = PAYLOAD + "-probe-" + UUID.randomUUID();
        sendEventually(destination, probe);
        assertReceived(received, probe);
        received.clear();
        return new Subscribed(subscriptionId.get(), received);
    }

    private void sendEventually(String destination, String payload) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(titanTemplate.send(destination, payload)).isNotNull());
    }

    private void unsubscribeEventually(String subscriptionId) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .ignoreExceptions()
                .untilAsserted(() -> assertThat(titanTemplate.unsubscribe(subscriptionId)).isNotNull());
    }

    private static void assertReceived(BlockingQueue<String> received, String payload) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(received).contains(payload));
    }

    private void awaitListenerReady() {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(listenerRegistry.isRunning()).isTrue());

        String probe = PAYLOAD + "-listener-probe-" + UUID.randomUUID();
        sendEventually(SmokeListener.DESTINATION, probe);
        assertReceived(smokeListener.received(), probe);
        smokeListener.clear();
    }

    private static String body(StompFrames frame) {
        return new String(frame.body(), StandardCharsets.UTF_8);
    }

    /** A live subscription: what the client called it, and what it has delivered. */
    private record Subscribed(String id, BlockingQueue<String> received) {
    }
}
