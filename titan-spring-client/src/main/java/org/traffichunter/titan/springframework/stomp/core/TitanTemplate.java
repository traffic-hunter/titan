package org.traffichunter.titan.springframework.stomp.core;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * Default {@link StompOperations} implementation.
 * Delegates every operation to the active {@link TitanClient} resolved through
 * {@link TitanClientManager}, connecting on demand when no connection exists yet.
 *
 * <p>{@code send} and the blocking subscribe overload wait up to
 * {@link TitanClientManager#connectTimeoutMillis()}.
 *
 * @author yun
 */
public final class TitanTemplate implements StompOperations {

    private static final Handler<StompFrames> NOOP_HANDLER = frame -> { };

    private final TitanClientManager clientManager;

    public TitanTemplate(TitanClientManager clientManager) {
        this.clientManager = clientManager;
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
