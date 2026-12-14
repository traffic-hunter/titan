/*
 * Copyright 2025 traffic-hunter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traffichunter.titan.dispatch.exporter;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.channel.stomp.StompClientChannel;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.channel.stomp.StompServerChannel;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscription;
import org.traffichunter.titan.core.message.Message;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.IdGenerator;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.dispatch.DispatchMetrics;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.time.Duration;

/**
 * Dispatch exporter for STOMP subscriptions.
 *
 * <p>The exporter asks the server connection for subscriptions matching the
 * destination within the group, then emits a STOMP {@code MESSAGE} frame per
 * subscription. The {@code subscription} header is copied from the subscription
 * id owned by that client session, so a connection with several subscriptions
 * can tell them apart. The {@code group} header is added
 * only for groups other than the default, so clients that never send the header
 * never see it. The {@code message-id} names the message, so every subscriber of
 * one message receives the same value. The {@code content-type} the producer sent is
 * copied when there was one.</p>
 *
 * <p>The frames for one message share its body as one byte array. No frame holds the
 * payload buffer.</p>
 *
 * <p>Whether a subscriber can take the write is decided on that connection's own event loop,
 * right before the write, so no flush or other writer can change the answer in between. The
 * returned stage completes when every subscriber has been handed a frame or skipped. Socket
 * writes may finish later.</p>
 *
 * @author yun
 */
public class StompDispatchExporter implements DispatchExporter {

    private static final Logger log = LoggerFactory.getLogger(StompDispatchExporter.class);

    /** An attempt that has waited longer than this for its event loop skips the send. */
    private static final Duration EXPORT_TIMEOUT = Duration.ofSeconds(5);

    private final StompServerChannel serverConnection;
    private final SlowConsumerMetrics slowConsumerMetrics;
    private final DispatchMetrics dispatchMetrics;
    private final long exportTimeoutNanos;

    public StompDispatchExporter(StompServerChannel serverConnection) {
        this(serverConnection, SlowConsumerMetrics.global());
    }

    StompDispatchExporter(StompServerChannel serverConnection, SlowConsumerMetrics slowConsumerMetrics) {
        this(serverConnection, slowConsumerMetrics, DispatchMetrics.global(), EXPORT_TIMEOUT);
    }

    StompDispatchExporter(
            StompServerChannel serverConnection,
            SlowConsumerMetrics slowConsumerMetrics,
            DispatchMetrics dispatchMetrics,
            Duration exportTimeout
    ) {
        this.serverConnection = serverConnection;
        this.slowConsumerMetrics = slowConsumerMetrics;
        this.dispatchMetrics = dispatchMetrics;
        this.exportTimeoutNanos = exportTimeout.toNanos();
    }

    @Override
    public String name() {
        return "stomp";
    }

    @Override
    public CompletionStage<@Nullable Void> export(String group, Destination destination, Buffer message) {
        // The caller may release the message as soon as this returns, and the loop hops outlive it.
        return fanout(group, destination, List.of(new Outgoing(IdGenerator.uuid(), message.getBytes(), null)));
    }

    @Override
    public CompletionStage<@Nullable Void> export(String group, Destination destination, Message message) {
        return fanout(group, destination, List.of(outgoing(message)));
    }

    /** Hands every subscriber the whole block with one attempt and one write. */
    @Override
    public CompletionStage<@Nullable Void> export(String group, Destination destination, List<Message> block) {
        List<Outgoing> messages = new ArrayList<>(block.size());
        for (Message message : block) {
            messages.add(outgoing(message));
        }
        return fanout(group, destination, messages);
    }

    private CompletionStage<@Nullable Void> fanout(String group, Destination destination, List<Outgoing> messages) {
        long deadlineNanos = System.nanoTime() + exportTimeoutNanos;
        List<StompServerSubscription> subscriptions =
                serverConnection.subscriptions().findByDestination(group, destination);
        dispatchMetrics.recordDeliveryAttempts((long) subscriptions.size() * messages.size());

        List<CompletableFuture<?>> writes = new ArrayList<>(subscriptions.size());
        for (StompServerSubscription subscription : subscriptions) {
            writes.add(export(group, destination, subscription, messages, deadlineNanos));
        }

        // allOf completes with null but is declared without @Nullable.
        @SuppressWarnings("NullAway")
        CompletionStage<@Nullable Void> all = CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
        return all;
    }

    private CompletableFuture<@Nullable Void> export(
            String group,
            Destination destination,
            StompServerSubscription subscription,
            List<Outgoing> messages,
            long deadlineNanos
    ) {
        StompClientChannel clientChannel = subscription.getConnection();
        NetChannel channel = clientChannel.channel();
        CompletableFuture<@Nullable Void> result = new CompletableFuture<>();
        Runnable attempt = () -> {
            try {
                if (System.nanoTime() - deadlineNanos >= 0) {
                    slowConsumerMetrics.recordSkippedMessages(messages.size());
                    return;
                }
                // Asked once for the block, so a subscriber that cannot take it misses all of it.
                if (!channel.isWritable()) {
                    slowConsumerMetrics.recordSkippedMessages(messages.size());
                    return;
                }

                List<StompFrame> frames = new ArrayList<>(messages.size());
                for (Outgoing message : messages) {
                    StompFrame frame = StompFrame.create(StompHeaders.create(), StompCommand.MESSAGE, message.body());
                    frame.addHeader(StompHeaders.Elements.DESTINATION, destination.path());
                    frame.addHeader(StompHeaders.Elements.SUBSCRIPTION, subscription.id());
                    frame.addHeader(StompHeaders.Elements.MESSAGE_ID, message.messageId());
                    if (!DestinationGroups.isDefault(group)) {
                        frame.addHeader(StompHeaders.Elements.GROUP, group);
                    }
                    String contentType = message.contentType();
                    if (contentType != null) {
                        frame.addHeader(StompHeaders.Elements.CONTENT_TYPE, contentType);
                    }
                    frames.add(frame);
                }

                // Socket drain is the connection's own pace and must not hold the next queue message.
                if (System.nanoTime() - deadlineNanos >= 0) {
                    slowConsumerMetrics.recordSkippedMessages(messages.size());
                    return;
                }
                if (frames.size() == 1) {
                    clientChannel.send(frames.getFirst());
                } else {
                    clientChannel.send(frames);
                }
            } catch (RuntimeException error) {
                log.warn("Failed to hand STOMP frame to subscriber. destination={}, subscription={}",
                        destination.path(), subscription.id(), error);
            } finally {
                result.complete(null);
            }
        };

        try {
            channel.eventLoop().execute(attempt);
        } catch (RejectedExecutionException e) {
            // The loop is shutting down, which leaves the subscriber as unreachable as a closed one.
            result.complete(null);
        }
        return result;
    }

    private static Outgoing outgoing(Message message) {
        return new Outgoing(IdGenerator.uuid(), message.getBody(), message.getContentType());
    }

    private record Outgoing(String messageId, byte[] body, @Nullable String contentType) { }
}
