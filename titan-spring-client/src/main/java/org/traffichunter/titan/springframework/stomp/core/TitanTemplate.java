package org.traffichunter.titan.springframework.stomp.core;

import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.converter.MessageConverter;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.springframework.stomp.messaging.converter.TitanMessageConverters;

/**
 * Default {@link StompOperations} implementation.
 * Delegates every operation to the active {@link TitanClient} resolved through
 * {@link TitanClientManager}, connecting on demand when no connection exists yet.
 *
 * <p>{@code convertAndSend} payloads go through the given message converter, by default
 * {@link TitanMessageConverters#create()}. {@code send}, {@code convertAndSend} and the blocking
 * subscribe overload wait up to
 * {@link TitanClientManager#connectTimeoutMillis()}.
 *
 * @author yun
 */
public final class TitanTemplate implements StompOperations {

    private static final Handler<StompFrames> NOOP_HANDLER = frame -> { };

    private final TitanClientManager clientManager;
    private final MessageConverter messageConverter;

    public TitanTemplate(TitanClientManager clientManager) {
        this(clientManager, TitanMessageConverters.create());
    }

    public TitanTemplate(TitanClientManager clientManager, MessageConverter messageConverter) {
        this.clientManager = clientManager;
        this.messageConverter = messageConverter;
    }

    @Override
    public CompletableFuture<StompFrames> sendAsync(String destination, byte[] payload) {
        return connection().send(destination, Buffer.heap().alloc(payload));
    }

    @Override
    public CompletableFuture<StompFrames> sendAsync(String destination, byte[] payload, Map<Elements, String> headers) {
        return connection().send(destination, Buffer.heap().alloc(payload), headers);
    }

    @Override
    public CompletableFuture<StompFrames> sendAsync(String group, String destination, byte[] payload) {
        return connection().send(group, destination, Buffer.heap().alloc(payload));
    }

    @Override
    public CompletableFuture<StompFrames> sendAsync(
            String group,
            String destination,
            byte[] payload,
            Map<Elements, String> headers
    ) {
        return connection().send(group, destination, Buffer.heap().alloc(payload), headers);
    }

    @Override
    public StompFrames send(String destination, byte[] payload) throws Exception {
        return await(sendAsync(destination, payload));
    }

    @Override
    public StompFrames send(String destination, byte[] payload, Map<Elements, String> headers) throws Exception {
        return await(sendAsync(destination, payload, headers));
    }

    @Override
    public StompFrames send(String group, String destination, byte[] payload) throws Exception {
        return await(sendAsync(group, destination, payload));
    }

    @Override
    public StompFrames send(
            String group,
            String destination,
            byte[] payload,
            Map<Elements, String> headers
    ) throws Exception {
        return await(sendAsync(group, destination, payload, headers));
    }

    @Override
    public CompletableFuture<StompFrames> convertAndSendAsync(String destination, Object payload) {
        Map<Elements, String> headers = new EnumMap<>(Elements.class);
        byte[] body = convert(payload, headers);
        return sendAsync(destination, body, headers);
    }

    @Override
    public CompletableFuture<StompFrames> convertAndSendAsync(String group, String destination, Object payload) {
        return convertAndSendAsync(group, destination, payload, Map.of());
    }

    @Override
    public CompletableFuture<StompFrames> convertAndSendAsync(
            String group,
            String destination,
            Object payload,
            Map<Elements, String> headers
    ) {
        Map<Elements, String> merged = new EnumMap<>(Elements.class);
        merged.putAll(headers);
        byte[] body = convert(payload, merged);
        return sendAsync(group, destination, body, merged);
    }

    @Override
    public StompFrames convertAndSend(String destination, Object payload) throws Exception {
        return await(convertAndSendAsync(destination, payload));
    }

    @Override
    public StompFrames convertAndSend(String group, String destination, Object payload) throws Exception {
        return await(convertAndSendAsync(group, destination, payload));
    }

    @Override
    public StompFrames convertAndSend(
            String group,
            String destination,
            Object payload,
            Map<Elements, String> headers
    ) throws Exception {
        return await(convertAndSendAsync(group, destination, payload, headers));
    }

    @Override
    public CompletableFuture<String> subscribe(String destination, Handler<StompFrames> handler) {
        return connection().subscribe(destination, handler);
    }

    @Override
    public CompletableFuture<String> subscribe(String group, String destination, Handler<StompFrames> handler) {
        return connection().subscribe(group, destination, handler);
    }

    @Override
    public CompletableFuture<String> subscribe(
            String group,
            String destination,
            Map<Elements, String> headers,
            Handler<StompFrames> handler
    ) {
        return connection().subscribe(group, destination, headers, handler);
    }

    @Override
    public CompletableFuture<String> subscribe(String destination, Map<Elements, String> headers, Handler<StompFrames> handler) {
        return connection().subscribe(destination, headers, handler);
    }

    @Override
    public CompletableFuture<StompFrames> unsubscribe(String subscriptionId) {
        return connection().unsubscribe(subscriptionId);
    }

    @Override
    public CompletableFuture<StompFrames> unsubscribe(String subscriptionId, Map<Elements, String> headers) {
        return connection().unsubscribe(subscriptionId, headers);
    }

    @Override
    public CompletableFuture<StompFrames> ack(String messageId) {
        return connection().ack(messageId);
    }

    @Override
    public CompletableFuture<StompFrames> nack(String messageId) {
        return connection().nack(messageId);
    }

    @Override
    public CompletableFuture<StompFrames> disconnect() {
        return connection().disconnect();
    }

    public String subscribe(String destination) throws Exception {
        return await(subscribe(destination, NOOP_HANDLER));
    }

    /** Writes the payload with the converters and adds their content type unless one is set. */
    private byte[] convert(Object payload, Map<Elements, String> headers) {
        if (payload instanceof Buffer) {
            throw new IllegalArgumentException("convertAndSend does not take a Titan Buffer");
        }
        Object body = payload;
        if (payload instanceof ByteBuffer buffer) {
            byte[] bytes = new byte[buffer.remaining()];
            buffer.duplicate().get(bytes);
            body = bytes;
        }

        Message<?> message = messageConverter.toMessage(body, null);
        if (message == null || !(message.getPayload() instanceof byte[] bytes)) {
            throw new MessageConversionException("No message converter can write "
                    + payload.getClass().getName() + "; add Jackson to the application or register a titanMessageConverter bean");
        }
        Object contentType = message.getHeaders().get(MessageHeaders.CONTENT_TYPE);
        if (contentType != null) {
            headers.putIfAbsent(Elements.CONTENT_TYPE, contentType.toString());
        }
        return bytes;
    }

    private <T> T await(CompletableFuture<T> future) throws Exception {
        return future.get(clientManager.connectTimeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private TitanClient connection() {
        try {
            return clientManager.connection();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to resolve active STOMP connection", e);
        }
    }
}
