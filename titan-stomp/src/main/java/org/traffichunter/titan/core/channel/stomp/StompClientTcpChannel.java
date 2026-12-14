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
package org.traffichunter.titan.core.channel.stomp;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.checkerframework.checker.mustcall.qual.Owning;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.channel.*;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompClientSubscription;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompSubscriptions;
import org.traffichunter.titan.core.util.concurrent.Completable;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.util.concurrent.ScheduledPromise;
import org.traffichunter.titan.core.transport.stomp.option.StompSessionOption;
import org.traffichunter.titan.core.util.Assert;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.IdGenerator;
import org.traffichunter.titan.core.util.buffer.Buffer;

import static org.traffichunter.titan.core.codec.stomp.StompFrame.create;
import static org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;

/**
 * @author yun
 */
public class StompClientTcpChannel implements StompClientChannel {

    private static final Logger log = LoggerFactory.getLogger(StompClientTcpChannel.class);

    private static final int FRAME_HEADER_CAPACITY_HINT = 256;

    private final String sessionId = IdGenerator.randomId16("session");
    private final NetChannel netChannel;
    private final StompClientHandler stompClientHandler;
    private final StompSessionOption option;

    private final StompSubscriptions<StompClientSubscription> subscriptions = new StompSubscriptions<>();
    private final Map<Long, ScheduledPromise<?>> pingPongTaskMap = new HashMap<>();
    private final Map<String, Promise<Void>> receiptMap = new HashMap<>();
    private final AtomicLong timer = new AtomicLong();

    private final Promise<Void> connectPromise;
    private Handler<StompClientChannel> closeHandler = connection -> {};
    private Handler<StompClientChannel> connectionDroppedHandler = connection -> {};
    private Handler<Throwable> exceptionHandler = error -> {};
    private volatile boolean stompConnected;
    private volatile boolean closeNotified;

    private long pingTimer = -1;
    private long pongTimer = -1;

    StompClientTcpChannel(
            ChannelHandShakeEventListener channelHandShakeEventListener,
            StompSessionOption option
    ) throws IOException {
        this(NetChannel.open(channelHandShakeEventListener), option, handler -> {});
    }

    StompClientTcpChannel(
            ChannelHandShakeEventListener channelHandShakeEventListener,
            StompSessionOption option,
            Handler<StompClientHandler> clientHandlerConfigurer
    ) throws IOException {
        this(NetChannel.open(channelHandShakeEventListener), option, clientHandlerConfigurer);
    }

    StompClientTcpChannel(NetChannel netChannel, StompSessionOption option) {
        this(netChannel, option, handler -> {});
    }

    StompClientTcpChannel(
            NetChannel netChannel,
            StompSessionOption option,
            Handler<StompClientHandler> clientHandlerConfigurer
    ) {
        this.netChannel = netChannel;
        this.stompClientHandler = StompClientHandler.create();
        clientHandlerConfigurer.handle(this.stompClientHandler);
        this.option = option;
        this.connectPromise = Promise.newPromise(eventLoop());
        netChannel.closeHandler(ignored -> transportClosed());
    }

    @Override
    public NetChannel channel() {
        return netChannel;
    }

    @Override
    public String session() {
        return sessionId;
    }

    @Override
    public Instant setLastActivatedAt() {
        return netChannel.setLastActivatedAt();
    }

    @Override
    public Instant lastActivatedAt() {
        return netChannel.lastActivatedAt();
    }

    @Override
    public String version() {
        return option.version().getVersion();
    }

    @Override
    public StompSessionOption option() {
        return option;
    }

    @Override
    public Promise<StompFrame> disconnect() {
        StompFrame frame = create(StompHeaders.create(), StompCommand.DISCONNECT);
        frame.addHeader(Elements.RECEIPT, IdGenerator.uuid());
        return disconnect(frame);
    }

    @Override
    public Promise<StompFrame> disconnect(StompFrame frame) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        if (netChannel.isActive()) {
            send(frame, framePromise);
            framePromise.addListener(f -> close());
            try {
                eventLoop().schedule(() -> {
                    if (framePromise.trySuccess(frame)) {
                        close();
                    }
                }, 100, TimeUnit.MILLISECONDS);
            } catch (RuntimeException error) {
                framePromise.tryFail(error);
            }
        } else {
            return framePromise.fail(new IllegalStateException("Channel is not active"));
        }

        return framePromise;
    }

    @Override
    public Promise<StompFrame> begin(String id) {
        return begin(id, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> begin(String id, StompHeaders headers) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        headers.put(Elements.TRANSACTION, id);
        send(create(headers, StompCommand.BEGIN), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> commit(String id) {
        return commit(id, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> commit(String id, StompHeaders headers) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        headers.put(Elements.TRANSACTION, id);
        send(create(headers, StompCommand.COMMIT), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> abort(String id) {
        return abort(id, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> abort(String id, StompHeaders headers) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        headers.put(Elements.TRANSACTION, id);
        send(create(headers, StompCommand.ABORT), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> ack(String id) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.ID, id);
        send(create(headers, StompCommand.ACK), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> ack(String id, String txId) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.ID, id);
        headers.put(Elements.TRANSACTION, txId);
        send(create(headers, StompCommand.ACK), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> nack(String id) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.ID, id);
        send(create(headers, StompCommand.NACK), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> nack(String id, String txId) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.ID, id);
        headers.put(Elements.TRANSACTION, txId);
        send(create(headers, StompCommand.NACK), framePromise);
        return framePromise;
    }

    @Override
    public Promise<StompFrame> send(StompFrame frame) {
        Promise<StompFrame> framePromise = Promise.newPromise(eventLoop());
        send(frame, framePromise);
        return framePromise;
    }

    @Override
    public Promise<Void> send(List<StompFrame> frames) {
        Promise<Void> promise = Promise.newPromise(eventLoop());
        send(frames, promise);
        return promise;
    }

    @Override
    public Promise<StompFrame> send(String destination, @Owning Buffer body) {
        return send(destination, body, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> send(String destination, @Owning Buffer body, StompHeaders headers) {
        try {
            return send(destination, create(headers, StompCommand.SEND, body.getBytes()));
        } finally {
            body.release();
        }
    }

    @Override
    public Promise<StompFrame> send(String destination, StompFrame body) {
        body.addHeader(Elements.DESTINATION, destination);
        return send(body);
    }

    @Override
    public Promise<StompFrame> subscribe(String destination) {
        return subscribe(destination, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> subscribe(String destination, StompHeaders headers) {
        return subscribe(destination, headers, frame -> { });
    }

    @Override
    public Promise<StompFrame> subscribe(String destination, Handler<StompFrame> handler) {
        return subscribe(destination, StompHeaders.create(), handler);
    }

    @Override
    public Promise<StompFrame> subscribe(String destination, StompHeaders headers, Handler<StompFrame> handler) {
        String id = headers.getOrDefault(Elements.ID, destination);

        if (subscriptions.find(id) != null) {
            return Promise.failedPromise(netChannel.eventLoop(), new StompNetChannelException("Subscription already exists"));
        }

        StompClientSubscription stompSubscription = StompClientSubscription.builder()
                .id(id)
                .destination(destination)
                .handler(handler)
                .build();

        subscriptions.register(stompSubscription);

        if (!headers.containsKey(Elements.ID)) {
            headers.put(Elements.ID, id);
        }
        headers.put(Elements.DESTINATION, destination);

        return send(create(headers, StompCommand.SUBSCRIBE));
    }

    @Override
    public Promise<StompFrame> unsubscribe(String destination) {
        return unsubscribe(destination, StompHeaders.create());
    }

    @Override
    public Promise<StompFrame> unsubscribe(String destination, StompHeaders headers) {
        String id = headers.get(Elements.ID);
        if (id == null) {
            return Promise.failedPromise(netChannel.eventLoop(), new StompNetChannelException("Missing id header"));
        }

        StompClientSubscription stompSubscription = subscriptions.find(id);
        if (stompSubscription == null) {
            return Promise.failedPromise(netChannel.eventLoop(), new StompNetChannelException("Subscription already not exists"));
        }

        subscriptions.unregister(id);
        return send(create(headers, StompCommand.UNSUBSCRIBE));
    }

    @Override
    public Promise<StompFrame> error(StompFrame frame) {
        return send(frame);
    }

    @Override
    public List<StompClientSubscription> subscriptions() {
        return subscriptions.values();
    }

    @Override
    public @Nullable StompClientSubscription subscription(String id) {
        return subscriptions.find(id);
    }

    @Override
    public void setHeartbeat(long ping, long pong, Runnable handler) {
        cancelHeartbeat();

        if (ping > 0) {
            pingTimer = setInterval(ping, ping, handler);
        }
        if (pong > 0) {
            pongTimer = setInterval(pong, pong, () -> {
                long d = Duration.between(netChannel.lastActivatedAt(), Instant.now()).toMillis();
                if (d > pong * 2) {
                    connectionDroppedHandler.handle(this);
                    close();
                }
            });
        }
    }

    @Override
    public void receipt(String receiptId) {
        if (receiptId.isBlank()) {
            return;
        }

        Promise<Void> resultPromise = receiptMap.remove(receiptId);
        if (resultPromise != null) {
            resultPromise.success();
        }
    }

    @Override
    public void failReceipt(String receiptId, Throwable error) {
        if (receiptId.isBlank()) {
            return;
        }
        Promise<Void> resultPromise = receiptMap.remove(receiptId);
        if (resultPromise != null) {
            resultPromise.fail(error);
        }
    }

    @Override
    public void connected() {
        if (netChannel.isConnected() && !stompConnected) {
            stompConnected = true;
        }

        if (!connectPromise.isDone()) {
            connectPromise.success();
        }
    }

    @Override
    public void failConnect(Throwable error) {
        if (!connectPromise.isDone()) {
            connectPromise.fail(error);
        }
    }

    @Override
    public StompClientChannel closeHandler(Handler<StompClientChannel> handler) {
        this.closeHandler = handler;
        return this;
    }

    @Override
    public StompClientChannel connectionDroppedHandler(Handler<StompClientChannel> handler) {
        this.connectionDroppedHandler = handler;
        return this;
    }

    @Override
    public StompClientChannel exceptionHandler(Handler<Throwable> handler) {
        this.exceptionHandler = handler;
        return this;
    }

    @Override
    public Promise<Void> connectedPromise() {
        return connectPromise;
    }

    @Override
    public StompClientHandler handler() {
        return stompClientHandler;
    }

    @Override
    public boolean isConnected() {
        return netChannel.isConnected() && stompConnected;
    }

    @Override
    public void close() {
        stompConnected = false;
        cancelHeartbeat();
        failConnect(new StompNetChannelException("Channel closed before STOMP connect completed"));
        receiptMap.values().forEach(promise ->
                promise.fail(new StompNetChannelException("Channel closed before receipt received")));
        receiptMap.clear();
        pingPongTaskMap.clear();
        netChannel.close();
        notifyClosed();
    }

    private void send(List<StompFrame> frames, Completable<Void> promise) {
        if (frames.isEmpty()) {
            promise.success();
            return;
        }
        try {
            IOEventLoop eventLoop = eventLoop();
            if (!eventLoop.inEventLoop()) {
                eventLoop.execute(() -> send(frames, promise));
                return;
            }

            if (!netChannel.isActive() || !netChannel.isConnected()) {
                promise.fail(new StompNetChannelException("Channel is closed"));
                close();
                return;
            }

            int bodyBytes = 0;
            for (StompFrame frame : frames) {
                byte[] body = frame.body();
                if (body.length > 0 && !frame.getHeaders().containsKey(Elements.CONTENT_LENGTH)) {
                    frame.addHeader(Elements.CONTENT_LENGTH, String.valueOf(body.length));
                }
                bodyBytes += body.length;
            }

            write(frames, bodyBytes)
                    .onSuccess(ignored -> promise.success())
                    .onFailure(error -> {
                        promise.tryFail(new StompNetChannelException("Failed to write STOMP frames", error));
                        log.error("Failed to write STOMP frames. session={}, frames={}", sessionId, frames.size(), error);
                        try {
                            exceptionHandler.handle(error);
                        } finally {
                            close();
                        }
                    });
        } catch (RuntimeException e) {
            promise.tryFail(new StompNetChannelException("Failed to write STOMP frames", e));
            log.error("Failed to write STOMP frames. session={}, frames={}", sessionId, frames.size(), e);
            try {
                exceptionHandler.handle(e);
            } finally {
                close();
            }
        }
    }

    /** Puts the frames into one buffer so the socket takes them with one write. */
    Promise<Void> write(List<StompFrame> frames, int bodyBytes) {
        Buffer buffer = Buffer.heap().alloc(bodyBytes + frames.size() * FRAME_HEADER_CAPACITY_HINT);
        try {
            for (StompFrame frame : frames) {
                Buffer encoded = frame.toBuffer();
                try {
                    buffer.accumulateBuffer(encoded);
                } finally {
                    encoded.release();
                }
            }
        } catch (RuntimeException e) {
            buffer.release();
            throw e;
        }
        return netChannel.writeAndFlush(buffer);
    }

    private void send(StompFrame frame, Completable<StompFrame> receiptPromise) {
        try {
            IOEventLoop eventLoop = eventLoop();
            if (!eventLoop.inEventLoop()) {
                eventLoop.execute(() -> send(frame, receiptPromise));
                return;
            }

            if (!netChannel.isActive() || !netChannel.isConnected()) {
                receiptPromise.fail(new StompNetChannelException("Channel is closed"));
                close();
                return;
            }

            byte[] body = frame.body();
            if (body.length > 0 && !frame.getHeaders().containsKey(Elements.CONTENT_LENGTH)) {
                frame.addHeader(Elements.CONTENT_LENGTH, String.valueOf(body.length));
            }

            String receiptId = frame.getHeader(Elements.RECEIPT);
            if (receiptId != null && !receiptId.isBlank()) {
                Promise<Void> resultPromise = Promise.newPromise(eventLoop);
                resultPromise.addListener(future -> {
                    if (future.isSuccess()) {
                        receiptPromise.success(frame);
                    } else {
                        Throwable error = future.error();
                        receiptPromise.fail(error == null
                                ? new StompNetChannelException("Failed to receive receipt") : error);
                    }
                });
                receiptMap.put(receiptId, resultPromise);
            }

            // On the server side the session counts as connected once CONNECTED goes out, whichever
            // connect handler sent it.
            if (frame.getCommand() == StompCommand.CONNECTED) {
                connected();
            }

            Promise<Void> write = netChannel.writeAndFlush(frame.toBuffer());
            write.onFailure(error -> {
                if (receiptId != null && !receiptId.isBlank()) {
                    receiptMap.remove(receiptId);
                }
                receiptPromise.tryFail(new StompNetChannelException("Failed to write STOMP frame", error));
                log.error("Failed to write STOMP frame. session={}, command={}", sessionId, frame.getCommand(), error);
                try {
                    exceptionHandler.handle(error);
                } finally {
                    close();
                }
            });
            if (receiptId == null || receiptId.isBlank()) {
                write.onSuccess(ignored -> receiptPromise.success(frame));
            }
        } catch (RuntimeException e) {
            String failedReceiptId = frame.getHeader(Elements.RECEIPT);
            if (failedReceiptId != null && !failedReceiptId.isBlank()) {
                receiptMap.remove(failedReceiptId);
            }
            receiptPromise.tryFail(new StompNetChannelException("Failed to write STOMP frame", e));
            log.error("Failed to write STOMP frame. session={}, command={}", sessionId, frame.getCommand(), e);
            try {
                exceptionHandler.handle(e);
            } finally {
                close();
            }
        }
    }

    private void notifyClosed() {
        if (closeNotified) {
            return;
        }
        closeNotified = true;
        closeHandler.handle(this);
    }

    private void cancelHeartbeat() {
        if (pingTimer >= 0) {
            cancelInterval(pingTimer);
            pingTimer = -1;
        }
        if (pongTimer >= 0) {
            cancelInterval(pongTimer);
            pongTimer = -1;
        }
    }

    private long setInterval(long initialDelay, long interval, Runnable handler) {
        if (initialDelay <= 0) {
            throw new StompNetChannelException("initialDelay must be greater than zero");
        }

        final long timerId = timer.incrementAndGet();
        EventLoop eventLoop = netChannel.eventLoop();

        final ScheduledPromise<?> scheduledTask =
                eventLoop.scheduleAtFixedRate(handler, initialDelay, interval, TimeUnit.MILLISECONDS);

        pingPongTaskMap.put(timerId, scheduledTask);
        return timerId;
    }

    private void cancelInterval(long timerId) {
        final ScheduledPromise<?> removeTask = pingPongTaskMap.remove(timerId);
        if (removeTask != null) {
            removeTask.cancel();
        }
    }

    private IOEventLoop eventLoop() {
        Assert.checkNotNull(netChannel, "netChannel is null");

        return netChannel.eventLoop();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof StompClientTcpChannel that)) {
            return false;
        }
        return this.netChannel.id().equals(that.netChannel.id());
    }

    @Override
    public int hashCode() {
        return netChannel.id().hashCode();
    }

    /** Reports a session the peer ended. A local close clears the flag before reaching here. */
    private void transportClosed() {
        boolean dropped = stompConnected;
        close();
        if (dropped) {
            connectionDroppedHandler.handle(this);
        }
    }
}
