package org.traffichunter.titan.springframework.stomp.core;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.util.Handler;

import static org.traffichunter.titan.core.codec.stomp.StompHeaders.*;

/**
 * Spring-facing STOMP operations implemented by {@link TitanTemplate}.
 *
 * <p>A payload is a {@code byte[]}, a {@code String} sent as UTF-8, or the remaining bytes of a
 * {@link ByteBuffer}. Titan copies the payload before the call returns, so the caller may reuse
 * it afterwards; a {@code ByteBuffer} keeps its position. {@code send} waits for the result and
 * {@code sendAsync} returns it as a future.</p>
 *
 * @author yun
 */
public interface StompOperations {

    /**
     * Sends a message and returns the transport result as a future.
     *
     * @param destination target STOMP destination
     * @param payload payload bytes
     * @return asynchronous send result
     */
    CompletableFuture<StompFrames> sendAsync(String destination, byte[] payload);

    CompletableFuture<StompFrames> sendAsync(String destination, byte[] payload, Map<Elements, String> headers);

    /**
     * Sends a message to a destination group and returns the transport result as a future.
     *
     * @param group destination group; blank means the default group
     * @param destination target STOMP destination
     * @param payload payload bytes
     * @return asynchronous send result
     */
    CompletableFuture<StompFrames> sendAsync(String group, String destination, byte[] payload);

    CompletableFuture<StompFrames> sendAsync(
            String group,
            String destination,
            byte[] payload,
            Map<Elements, String> headers
    );

    default CompletableFuture<StompFrames> sendAsync(String destination, String payload) {
        return sendAsync(destination, bytes(payload));
    }

    default CompletableFuture<StompFrames> sendAsync(String destination, String payload, Map<Elements, String> headers) {
        return sendAsync(destination, bytes(payload), headers);
    }

    default CompletableFuture<StompFrames> sendAsync(String group, String destination, String payload) {
        return sendAsync(group, destination, bytes(payload));
    }

    default CompletableFuture<StompFrames> sendAsync(
            String group,
            String destination,
            String payload,
            Map<Elements, String> headers
    ) {
        return sendAsync(group, destination, bytes(payload), headers);
    }

    default CompletableFuture<StompFrames> sendAsync(String destination, ByteBuffer payload) {
        return sendAsync(destination, bytes(payload));
    }

    default CompletableFuture<StompFrames> sendAsync(
            String destination,
            ByteBuffer payload,
            Map<Elements, String> headers
    ) {
        return sendAsync(destination, bytes(payload), headers);
    }

    default CompletableFuture<StompFrames> sendAsync(String group, String destination, ByteBuffer payload) {
        return sendAsync(group, destination, bytes(payload));
    }

    default CompletableFuture<StompFrames> sendAsync(
            String group,
            String destination,
            ByteBuffer payload,
            Map<Elements, String> headers
    ) {
        return sendAsync(group, destination, bytes(payload), headers);
    }

    /**
     * Sends a message and waits for the transport result.
     *
     * @param destination target STOMP destination
     * @param payload payload bytes
     * @return the resulting transport frame
     * @throws Exception when the send fails or the wait times out
     */
    StompFrames send(String destination, byte[] payload) throws Exception;

    StompFrames send(String destination, byte[] payload, Map<Elements, String> headers) throws Exception;

    /**
     * Sends a message to a destination group and waits for the transport result.
     *
     * @param group destination group; blank means the default group
     * @param destination target STOMP destination
     * @param payload payload bytes
     * @return the resulting transport frame
     * @throws Exception when the send fails or the wait times out
     */
    StompFrames send(String group, String destination, byte[] payload) throws Exception;

    StompFrames send(String group, String destination, byte[] payload, Map<Elements, String> headers) throws Exception;

    default StompFrames send(String destination, String payload) throws Exception {
        return send(destination, bytes(payload));
    }

    default StompFrames send(String destination, String payload, Map<Elements, String> headers) throws Exception {
        return send(destination, bytes(payload), headers);
    }

    default StompFrames send(String group, String destination, String payload) throws Exception {
        return send(group, destination, bytes(payload));
    }

    default StompFrames send(
            String group,
            String destination,
            String payload,
            Map<Elements, String> headers
    ) throws Exception {
        return send(group, destination, bytes(payload), headers);
    }

    default StompFrames send(String destination, ByteBuffer payload) throws Exception {
        return send(destination, bytes(payload));
    }

    default StompFrames send(String destination, ByteBuffer payload, Map<Elements, String> headers) throws Exception {
        return send(destination, bytes(payload), headers);
    }

    default StompFrames send(String group, String destination, ByteBuffer payload) throws Exception {
        return send(group, destination, bytes(payload));
    }

    default StompFrames send(
            String group,
            String destination,
            ByteBuffer payload,
            Map<Elements, String> headers
    ) throws Exception {
        return send(group, destination, bytes(payload), headers);
    }

    CompletableFuture<String> subscribe(String destination, Handler<StompFrames> handler);

    /**
     * Subscribes to a destination within a group.
     *
     * @param group destination group; blank means the default group
     * @param destination destination to subscribe to
     * @param handler handler for received MESSAGE frames
     * @return future containing the assigned subscription identifier
     */
    CompletableFuture<String> subscribe(String group, String destination, Handler<StompFrames> handler);

    /**
     * Subscribes to a destination within a group using additional SUBSCRIBE headers.
     *
     * @param group destination group; blank means the default group
     * @param destination destination to subscribe to
     * @param headers additional SUBSCRIBE headers
     * @param handler handler for received MESSAGE frames
     * @return future containing the assigned subscription identifier
     */
    CompletableFuture<String> subscribe(
            String group,
            String destination,
            Map<Elements, String> headers,
            Handler<StompFrames> handler
    );

    CompletableFuture<String> subscribe(String destination, Map<Elements, String> headers, Handler<StompFrames> handler);

    CompletableFuture<StompFrames> unsubscribe(String subscriptionId);

    CompletableFuture<StompFrames> unsubscribe(String subscriptionId, Map<Elements, String> headers);

    CompletableFuture<StompFrames> ack(String messageId);

    CompletableFuture<StompFrames> nack(String messageId);

    CompletableFuture<StompFrames> disconnect();

    private static byte[] bytes(String payload) {
        return payload.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] bytes(ByteBuffer payload) {
        ByteBuffer remaining = payload.slice();
        byte[] bytes = new byte[remaining.remaining()];
        remaining.get(bytes);
        return bytes;
    }
}
