package org.traffichunter.titan.springframework.stomp.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;
import org.springframework.core.MethodParameter;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.converter.AbstractMessageConverter;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.util.MimeType;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.springframework.stomp.TitanProperties;
import org.traffichunter.titan.springframework.stomp.messaging.TitanSpringMessageAdapter;
import org.traffichunter.titan.springframework.stomp.messaging.converter.TitanMessageConverters;
import org.traffichunter.titan.springframework.stomp.messaging.resolver.TitanPayloadHandlerMethodArgumentResolver;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TitanTemplateTest {

    private TitanClient client;
    private TitanTemplate template;
    private StompFrames frame;

    @BeforeEach
    void setUp() {
        client = mock(TitanClient.class);
        frame = mock(StompFrames.class);

        when(client.connect()).thenReturn(CompletableFuture.completedFuture(client));
        when(client.isConnected()).thenReturn(true);
        template = new TitanTemplate(new TitanClientManager(client, new TitanProperties()));
    }

    @Test
    void blocking_send_string_delegates_to_connection() throws Exception {
        when(client.send(eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        StompFrames result = template.send("/topic/test", "hello");

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture());
        assertThat(result).isSameAs(frame);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void blocking_send_bytes_delegates_to_connection() throws Exception {
        when(client.send(eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        StompFrames result = template.send("/topic/test", "hello".getBytes(StandardCharsets.UTF_8));

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture());
        assertThat(result).isSameAs(frame);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void blocking_send_byte_buffer_copies_remaining_bytes() throws Exception {
        when(client.send(eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        ByteBuffer buffer = ByteBuffer.wrap("prefix-hello".getBytes(StandardCharsets.UTF_8));
        buffer.position("prefix-".length());

        StompFrames result = template.send("/topic/test", buffer);

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture());
        assertThat(result).isSameAs(frame);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void async_send_returns_connection_future() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.send(eq("/topic/test"), any(Buffer.class))).thenReturn(expected);

        CompletableFuture<StompFrames> result = template.sendAsync("/topic/test", "hello");

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture());
        assertThat(result).isSameAs(expected);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void async_send_byte_buffer_copies_remaining_bytes_and_keeps_the_position() {
        when(client.send(eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));
        ByteBuffer buffer = ByteBuffer.wrap("prefix-hello".getBytes(StandardCharsets.UTF_8));
        buffer.position("prefix-".length());

        template.sendAsync("/topic/test", buffer);

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture());
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        assertThat(buffer.position()).isEqualTo("prefix-".length());
    }

    @Test
    void async_send_with_a_group_and_headers_delegates_to_the_group_api() {
        Map<Elements, String> headers = Map.of(Elements.RECEIPT, "r-1");
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.send(eq("market"), eq("/topic/test"), any(Buffer.class), eq(headers))).thenReturn(expected);

        CompletableFuture<StompFrames> result =
                template.sendAsync("market", "/topic/test", "hello".getBytes(StandardCharsets.UTF_8), headers);

        assertThat(result).isSameAs(expected);
    }

    @Test
    void blocking_send_with_headers_waits_for_the_connection_result() throws Exception {
        Map<Elements, String> headers = Map.of(Elements.RECEIPT, "r-1");
        when(client.send(eq("/topic/test"), any(Buffer.class), eq(headers)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        assertThat(template.send("/topic/test", "hello", headers)).isSameAs(frame);
    }

    @Test
    void send_does_not_reach_the_client_when_connection_resolution_fails() {
        when(client.isConnected()).thenReturn(false);
        when(client.connect()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("unavailable")));

        assertThatThrownBy(() -> template.sendAsync("/topic/test", "hello"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to resolve active STOMP connection");
        verify(client, never()).send(any(String.class), any(Buffer.class));
    }

    @Test
    void operations_take_no_titan_buffer() {
        assertThat(StompOperations.class.getMethods())
                .flatExtracting(method -> List.of(method.getParameterTypes()))
                .doesNotContain(Buffer.class);
    }

    @Test
    void connects_through_manager_when_no_connection_exists() throws Exception {
        when(client.isConnected()).thenReturn(false);
        when(client.send(eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        StompFrames result = template.send("/topic/test", "hello");

        verify(client).start();
        verify(client).connect();
        assertThat(result).isSameAs(frame);
    }

    @Test
    void blocking_subscribe_delegates_to_connection() throws Exception {
        when(client.subscribe(eq("/topic/test"), any()))
                .thenReturn(CompletableFuture.completedFuture("sub-1"));

        String subscriptionId = template.subscribe("/topic/test");

        assertThat(subscriptionId).isEqualTo("sub-1");
        verify(client).subscribe(eq("/topic/test"), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void async_subscribe_returns_connection_future() {
        CompletableFuture<String> expected = CompletableFuture.completedFuture("sub-1");
        Handler<StompFrames> handler = frame -> { };
        when(client.subscribe("/topic/test", handler)).thenReturn(expected);

        CompletableFuture<String> result = template.subscribe("/topic/test", handler);

        assertThat(result).isSameAs(expected);
    }

    @Test
    void unsubscribe_uses_subscription_id() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.unsubscribe("sub-1")).thenReturn(expected);

        CompletableFuture<StompFrames> result = template.unsubscribe("sub-1");

        assertThat(result).isSameAs(expected);
        verify(client).unsubscribe("sub-1");
    }

    @Test
    void ack_delegates_to_connection() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.ack("msg-1")).thenReturn(expected);

        assertThat(template.ack("msg-1")).isSameAs(expected);
    }

    @Test
    void nack_delegates_to_connection() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.nack("msg-1")).thenReturn(expected);

        assertThat(template.nack("msg-1")).isSameAs(expected);
    }

    @Test
    void disconnect_delegates_to_connection() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.disconnect()).thenReturn(expected);

        CompletableFuture<StompFrames> result = template.disconnect();

        verify(client).disconnect();
        assertThat(result).isSameAs(expected);
    }

    @Test
    void blocking_send_with_a_group_delegates_to_the_group_api() throws Exception {
        when(client.send(eq("market"), eq("/topic/test"), any(Buffer.class)))
                .thenReturn(CompletableFuture.completedFuture(frame));

        StompFrames result = template.send("market", "/topic/test", "hello");

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("market"), eq("/topic/test"), payload.capture());
        assertThat(result).isSameAs(frame);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
    }

    @Test
    void subscribe_with_a_group_delegates_to_the_group_api() {
        CompletableFuture<String> expected = CompletableFuture.completedFuture("sub-1");
        Handler<StompFrames> handler = frames -> { };
        when(client.subscribe(eq("market"), eq("/topic/test"), eq(handler))).thenReturn(expected);

        assertThat(template.subscribe("market", "/topic/test", handler)).isSameAs(expected);
    }

    @Test
    void rejects_invalid_destination_synchronously() {
        when(client.subscribe(any(), any(Handler.class)))
                .thenThrow(new IllegalArgumentException("Invalid routing key"));

        assertThatThrownBy(() -> template.subscribe("/queue/invalid destination"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid routing key");
    }

    @Test
    void convert_and_send_writes_the_object_with_the_converter_and_its_content_type() throws Exception {
        TitanTemplate template = new TitanTemplate(
                new TitanClientManager(client, new TitanProperties()), new OrderConverter());
        when(client.send(eq("/topic/orders"), any(Buffer.class), any()))
                .thenReturn(CompletableFuture.completedFuture(frame));

        StompFrames result = template.convertAndSend("/topic/orders", new Order(42));

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        ArgumentCaptor<Map<Elements, String>> headers = headersCaptor();
        verify(client).send(eq("/topic/orders"), payload.capture(), headers.capture());
        assertThat(result).isSameAs(frame);
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("order:42");
        assertThat(headers.getValue()).containsEntry(Elements.CONTENT_TYPE, "application/x-order");
    }

    @Test
    void convert_and_send_writes_a_string_as_utf8_text() throws Exception {
        when(client.send(eq("/topic/test"), any(Buffer.class), any()))
                .thenReturn(CompletableFuture.completedFuture(frame));

        template.convertAndSend("/topic/test", "héllo");

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        ArgumentCaptor<Map<Elements, String>> headers = headersCaptor();
        verify(client).send(eq("/topic/test"), payload.capture(), headers.capture());
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("héllo");
        assertThat(headers.getValue()).containsEntry(Elements.CONTENT_TYPE, "text/plain;charset=UTF-8");
    }

    @Test
    void convert_and_send_copies_the_remaining_bytes_of_a_byte_buffer() {
        when(client.send(eq("/topic/test"), any(Buffer.class), any()))
                .thenReturn(CompletableFuture.completedFuture(frame));
        ByteBuffer buffer = ByteBuffer.wrap("prefix-hello".getBytes(StandardCharsets.UTF_8));
        buffer.position("prefix-".length());

        template.convertAndSendAsync("/topic/test", buffer);

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        verify(client).send(eq("/topic/test"), payload.capture(), any());
        assertThat(new String(payload.getValue().getBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        assertThat(buffer.position()).isEqualTo("prefix-".length());
    }

    @Test
    void convert_and_send_with_a_group_keeps_the_caller_headers_and_content_type() {
        CompletableFuture<StompFrames> expected = CompletableFuture.completedFuture(frame);
        when(client.send(eq("market"), eq("/topic/test"), any(Buffer.class), any())).thenReturn(expected);
        Map<Elements, String> headers = Map.of(Elements.RECEIPT, "r-1", Elements.CONTENT_TYPE, "text/csv");

        CompletableFuture<StompFrames> result = template.convertAndSendAsync("market", "/topic/test", "a,b", headers);

        ArgumentCaptor<Map<Elements, String>> sent = headersCaptor();
        verify(client).send(eq("market"), eq("/topic/test"), any(Buffer.class), sent.capture());
        assertThat(result).isSameAs(expected);
        assertThat(sent.getValue())
                .containsEntry(Elements.RECEIPT, "r-1")
                .containsEntry(Elements.CONTENT_TYPE, "text/csv");
    }

    @Test
    void convert_and_send_fails_before_sending_when_no_converter_writes_the_payload() {
        TitanTemplate template = new TitanTemplate(
                new TitanClientManager(client, new TitanProperties()), new StringMessageConverter());

        assertThatThrownBy(() -> template.convertAndSendAsync("/topic/orders", new Order(42)))
                .isInstanceOf(MessageConversionException.class)
                .hasMessageContaining(Order.class.getName())
                .hasMessageContaining("titanMessageConverter");
        verify(client, never()).send(any(), any(Buffer.class), any());
    }

    @Test
    void convert_and_send_refuses_a_titan_buffer() {
        Buffer buffer = Buffer.heap().alloc("hello".getBytes(StandardCharsets.UTF_8));
        try {
            assertThatThrownBy(() -> template.convertAndSendAsync("/topic/test", buffer))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Titan Buffer");
        } finally {
            buffer.release();
        }
        verify(client, never()).send(any(), any(Buffer.class), any());
    }

    @Test
    void convert_and_send_writes_json_that_a_listener_reads_back() throws Exception {
        when(client.send(eq("/topic/orders"), any(Buffer.class), any()))
                .thenReturn(CompletableFuture.completedFuture(frame));

        template.convertAndSend("/topic/orders", new Order(42));

        ArgumentCaptor<Buffer> payload = ArgumentCaptor.forClass(Buffer.class);
        ArgumentCaptor<Map<Elements, String>> headers = headersCaptor();
        verify(client).send(eq("/topic/orders"), payload.capture(), headers.capture());
        byte[] body = payload.getValue().getBytes();
        assertThat(new String(body, StandardCharsets.UTF_8)).isEqualTo("{\"id\":42}");
        assertThat(headers.getValue()).containsEntry(Elements.CONTENT_TYPE, "application/json");

        Message<byte[]> received = TitanSpringMessageAdapter.from(
                StompFrame.create(StompHeaders.create(), StompCommand.MESSAGE, body));
        Object order = new TitanPayloadHandlerMethodArgumentResolver(TitanMessageConverters.create())
                .resolveArgument(new MethodParameter(OrderListener.class.getMethod("onOrder", Order.class), 0), received);
        assertThat(order).isEqualTo(new Order(42));
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Map<Elements, String>> headersCaptor() {
        return ArgumentCaptor.forClass(Map.class);
    }

    record Order(int id) { }

    static final class OrderListener {
        public void onOrder(Order order) {
        }
    }

    private static final class OrderConverter extends AbstractMessageConverter {

        OrderConverter() {
            super(new MimeType("application", "x-order"));
        }

        @Override
        protected boolean supports(Class<?> clazz) {
            return Order.class == clazz;
        }

        @Override
        protected Object convertToInternal(Object payload, @Nullable MessageHeaders headers, @Nullable Object hint) {
            return ("order:" + ((Order) payload).id()).getBytes(StandardCharsets.UTF_8);
        }
    }
}
