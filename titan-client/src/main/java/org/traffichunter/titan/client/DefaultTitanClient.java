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
package org.traffichunter.titan.client;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import org.checkerframework.checker.mustcall.qual.Owning;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.resilience.retry.RetryExecutor;
import org.traffichunter.titan.core.resilience.retry.RetryExecutors;
import org.traffichunter.titan.core.resilience.retry.RetryResult;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * Default {@link TitanClient} implementation. It holds the client state.
 *
 * <p>It manages the client lifecycle and delegates connection attempts to a
 * {@link StompClientDriver}. The public API stays the same when the physical connection changes.
 * Each new connection receives the user callbacks. An unexpected close or connection drop
 * starts retries according to the configured policy.</p>
 *
 * <p>An explicit {@link #disconnect()} changes the lifecycle state before closing the physical
 * connection, so it does not trigger reconnect. {@link #shutdown(long, TimeUnit)} additionally
 * cancels pending reconnect work and releases the runtime owned by the driver.</p>
 *
 * @author yun
 */
final class DefaultTitanClient implements TitanClient {

    private static final Logger log = LoggerFactory.getLogger(DefaultTitanClient.class);

    private final StompClientDriver driver;
    private final ClientConfiguration configuration;
    private final RetryExecutor reconnectExecutor;
    private final SubscriptionManager subscriptionManager = new SubscriptionManager();
    private final AtomicReference<Status> status = new AtomicReference<>(Status.INITIALIZED);
    private final AtomicReference<@Nullable RetryResult> reconnectResult = new AtomicReference<>();
    private final Worker worker;
    private final Object subscriptionLock = new Object();

    private @Nullable Restore restore;

    private volatile @Nullable StompConnection connection;
    private volatile Handler<StompFrames> errorHandler = ignored -> {};
    private volatile Handler<TitanClient> closeHandler = ignored -> {};
    private volatile Handler<TitanClient> connectionDroppedHandler = ignored -> {};
    private volatile Handler<TitanClient> pingHandler = ignored -> {};
    private volatile Handler<Throwable> exceptionHandler = ignored -> {};

    /**
     * Creates a client for the supplied transport driver.
     *
     * <p>The driver is not started by this constructor. Call {@link #start()} before
     * {@link #connect()}.</p>
     *
     * @param driver driver responsible for physical STOMP connections
     * @param worker serial context used for client state and callbacks
     */
    DefaultTitanClient(StompClientDriver driver, Worker worker) {
        this.driver = driver;
        this.configuration = driver.clientConfiguration();
        this.reconnectExecutor = RetryExecutors.eventLoopRetryExecutor(
                configuration.reconnectPolicy(),
                configuration.reconnectListener()
        );
        this.worker = worker;
    }

    /**
     * Creates a client using the worker supplied by the driver.
     *
     * @param driver driver responsible for runtime, worker, and physical connections
     */
    DefaultTitanClient(StompClientDriver driver) {
        this(driver, driver.worker());
    }

    @Override
    public String name() {
        return driver.name();
    }

    @Override
    public void start() {
        if (!status.compareAndSet(Status.INITIALIZED, Status.STARTING)) {
            throw new ClientException("Client is already started");
        }

        try {
            driver.start();
            status.set(Status.STARTED);
        } catch (RuntimeException error) {
            status.set(Status.INITIALIZED);
            throw error;
        }
    }

    @Override
    public CompletableFuture<TitanClient> connect() {
        if (!status.compareAndSet(Status.STARTED, Status.CONNECTING)) {
            return CompletableFuture.failedFuture(new ClientException(
                    status.get() == Status.INITIALIZED
                            ? "Client is not started"
                            : "Client is not ready to connect"
            ));
        }

        CompletableFuture<StompConnection> connectionFuture;
        try {
            connectionFuture = driver.connect(configuration.host(), configuration.port());
        } catch (RuntimeException error) {
            status.compareAndSet(Status.CONNECTING, Status.STARTED);
            return CompletableFuture.failedFuture(error);
        }

        return connectionFuture.thenApplyAsync(conn -> {
                    if (status.get() != Status.CONNECTING) {
                        conn.disconnect();
                        throw new ClientException("Client stopped while connecting");
                    }

                    bind(conn);
                    if (!status.compareAndSet(Status.CONNECTING, Status.CONNECTED)) {
                        conn.disconnect();
                        throw new ClientException("Client stopped while connecting");
                    }

                    if (!conn.isConnected()) {
                        handleConnectionLoss();
                    }
                    return (TitanClient) this;
                }, worker)
                .whenCompleteAsync((client, error) -> {
                    if (error != null) {
                        status.compareAndSet(Status.CONNECTING, Status.STARTED);
                    }
                }, worker);
    }

    @Override
    public CompletableFuture<StompFrames> send(String destination, @Owning Buffer payload) {
        StompConnection connection = activeConnection();
        if (connection == null) {
            payload.release();
            return notConnected();
        }

        return connection.send(destination, payload);
    }

    @Override
    public CompletableFuture<StompFrames> send(
            String destination,
            @Owning Buffer payload,
            Map<Elements, String> headers
    ) {
        StompConnection connection = activeConnection();
        if (connection == null) {
            payload.release();
            return notConnected();
        }

        return connection.send(destination, payload, headers);
    }

    @Override
    public CompletableFuture<String> subscribe(String destination, Handler<StompFrames> handler) {
        return subscribe(destination, Map.of(), handler);
    }

    @Override
    public CompletableFuture<String> subscribe(
            String destination,
            Map<Elements, String> headers,
            Handler<StompFrames> handler
    ) {
        StompConnection source = activeConnection();
        if (source == null) {
            return notConnected();
        }

        // The frame and the subscription kept for reconnect are built from one copy. Reading the
        // caller's map again after the SUBSCRIBE completes would let a map the caller kept
        // editing decide which group this subscription is restored into.
        Map<Elements, String> sent = Map.copyOf(headers);
        return source.subscribe(destination, sent, handler)
                .thenComposeAsync(subscriptionId -> {
                    StompHeaders stompHeaders = new StompHeaders(sent);
                    stompHeaders.put(Elements.ID, subscriptionId);
                    subscriptionManager.add(new Subscription(
                            subscriptionId,
                            Destination.create(destination),
                            stompHeaders,
                            handler
                    ));

                    StompConnection current = this.connection;
                    if (current != null && current != source) {
                        return current.subscribe(destination, stompHeaders.toMap(), handler)
                                .thenApply(ignored -> subscriptionId);
                    }
                    return CompletableFuture.completedFuture(subscriptionId);
                }, worker);
    }

    @Override
    public CompletableFuture<StompFrames> unsubscribe(String subscriptionId) {
        StompConnection source = forget(subscriptionId);
        if (source == null) {
            return notConnected();
        }

        return source.unsubscribe(subscriptionId)
                .thenComposeAsync(frames -> {
                    StompConnection current = this.connection;
                    if (current != null && current != source) {
                        return current.unsubscribe(subscriptionId).thenApply(ignored -> frames);
                    }
                    return CompletableFuture.completedFuture(frames);
                }, worker);
    }

    @Override
    public CompletableFuture<StompFrames> unsubscribe(String subscriptionId, Map<Elements, String> headers) {
        StompConnection source = forget(subscriptionId);
        if (source == null) {
            return notConnected();
        }

        return source.unsubscribe(subscriptionId, headers)
                .thenComposeAsync(frames -> {
                    StompConnection current = this.connection;
                    if (current != null && current != source) {
                        return current.unsubscribe(subscriptionId, headers).thenApply(ignored -> frames);
                    }
                    return CompletableFuture.completedFuture(frames);
                }, worker);
    }

    @Override
    public CompletableFuture<StompFrames> ack(String messageId) {
        StompConnection connection = activeConnection();
        if (connection == null) {
            return notConnected();
        }

        return connection.ack(messageId);
    }

    @Override
    public CompletableFuture<StompFrames> nack(String messageId) {
        StompConnection connection = activeConnection();
        if (connection == null) {
            return notConnected();
        }

        return connection.nack(messageId);
    }

    @Override
    public CompletableFuture<StompFrames> disconnect() {
        StompConnection connection = this.connection;
        if (connection == null || !status.compareAndSet(Status.CONNECTED, Status.STARTED)) {
            return notConnected();
        }

        cancelReconnect();
        return connection.disconnect()
                .whenCompleteAsync((frame, error) -> {
                    if (error != null && connection.isConnected()) {
                        status.compareAndSet(Status.STARTED, Status.CONNECTED);
                        return;
                    }

                    subscriptionManager.clear();
                    if (this.connection == connection) {
                        this.connection = null;
                    }
                }, worker);
    }

    @Override
    public TitanClient errorHandler(Handler<StompFrames> handler) {
        this.errorHandler = handler;
        return this;
    }

    @Override
    public TitanClient closeHandler(Handler<TitanClient> handler) {
        this.closeHandler = handler;
        return this;
    }

    @Override
    public TitanClient connectionDroppedHandler(Handler<TitanClient> handler) {
        this.connectionDroppedHandler = handler;
        return this;
    }

    @Override
    public TitanClient pingHandler(Handler<TitanClient> handler) {
        this.pingHandler = handler;
        return this;
    }

    @Override
    public TitanClient exceptionHandler(Handler<Throwable> handler) {
        this.exceptionHandler = handler;
        return this;
    }

    @Override
    public boolean isConnected() {
        return activeConnection() != null;
    }

    @Override
    public boolean isStarted() {
        return Status.isRunning(status.get());
    }

    @Override
    public boolean isShutdown() {
        return status.get() == Status.SHUTDOWN;
    }

    @Override
    public void shutdown(long timeout, TimeUnit unit) {
        if (!transitionToShuttingDown()) {
            return;
        }

        cancelReconnect();
        RuntimeException failure = null;
        try {
            reconnectExecutor.shutdown(timeout, unit);
        } catch (RuntimeException error) {
            failure = error;
        }
        try {
            driver.close(timeout, unit);
        } catch (RuntimeException error) {
            if (failure == null) {
                failure = error;
            } else {
                failure.addSuppressed(error);
            }
        } finally {
            subscriptionManager.clear();
            connection = null;
            status.set(Status.SHUTDOWN);
        }

        if (failure != null) {
            throw failure;
        }
    }

    ClientConfiguration configuration() {
        return configuration;
    }

    StompClientDriver driver() {
        return driver;
    }

    StompConnection connection() {
        StompConnection connection = this.connection;
        if (connection == null) {
            throw new IllegalStateException("STOMP client is not connected");
        }
        return connection;
    }

    private void bind(StompConnection connection) {
        this.connection = connection;
        connection.errorHandler(frame -> worker.execute(() ->
                notifyHandler(() -> errorHandler.handle(frame))
        ));
        connection.closeHandler(ignored -> worker.execute(() -> {
            if (this.connection == connection) {
                handleConnectionLoss();
                notifyHandler(() -> closeHandler.handle(this));
            }
        }));
        connection.connectionDroppedHandler(ignored -> worker.execute(() -> {
            if (this.connection == connection) {
                handleConnectionLoss();
                notifyHandler(() -> connectionDroppedHandler.handle(this));
            }
        }));
        connection.pingHandler(ignored -> worker.execute(() -> {
            if (this.connection == connection) {
                notifyHandler(() -> pingHandler.handle(this));
            }
        }));
        connection.exceptionHandler(error -> worker.execute(() -> {
            if (this.connection == connection) {
                notifyHandler(() -> exceptionHandler.handle(error));
            }
        }));
    }

    /**
     * Moves an active client back to connecting and starts one retry sequence.
     *
     * <p>Close and connection-drop callbacks may report the same failure. Only the first callback
     * that changes the status starts a reconnect attempt.</p>
     */
    private void handleConnectionLoss() {
        if (!status.compareAndSet(Status.CONNECTED, Status.CONNECTING)) {
            return;
        }

        RetryResult result = reconnectExecutor.retry(this::reconnect);

        RetryResult previous = reconnectResult.getAndSet(result);
        if (previous != null) {
            previous.cancel();
        }
        if (status.get() != Status.CONNECTING && reconnectResult.compareAndSet(result, null)) {
            result.cancel();
        }
    }

    /**
     * Performs one reconnect attempt on the retry executor.
     *
     * <p>Binds the replacement connection, then restores a snapshot of logical subscriptions
     * within one shared timeout. The client becomes connected only after every subscription is
     * restored and the replacement connection is still active. An exception triggers another
     * retry; a normal return ends the current retry sequence.</p>
     */
    private void reconnect() {
        if (status.get() != Status.CONNECTING) {
            return;
        }

        long timeoutNanos = configuration.connectTimeout().toNanos();
        StompConnection connection = await(
                driver.connect(configuration.host(), configuration.port()),
                timeoutNanos,
                "reconnecting STOMP client"
        );

        try {
            Restore started = await(worker.submit(() -> {
                if (status.get() != Status.CONNECTING) {
                    return null;
                }
                bind(connection);
                synchronized (subscriptionLock) {
                    // The snapshot and the bookkeeping that corrects it are published together.
                    // An unsubscribe therefore either runs before the snapshot is taken, and is
                    // not in it, or finds a restore it can correct.
                    Restore restore = new Restore(connection, subscriptionManager.subscriptions());
                    this.restore = restore;
                    return restore;
                }
            }), timeoutNanos, "preparing STOMP reconnect");

            if (started == null || status.get() != Status.CONNECTING) {
                connection.disconnect();
                return;
            }

            restoreSubscriptions(started, timeoutNanos);

            boolean connected = await(worker.submit(() -> {
                if (!connection.isConnected()) {
                    throw new ClientException("STOMP connection closed while restoring subscriptions");
                }
                synchronized (subscriptionLock) {
                    boolean result = status.compareAndSet(Status.CONNECTING, Status.CONNECTED);
                    // Kept until the client reports itself connected, so an unsubscribe that
                    // arrives in between is still sent on the connection the restore used.
                    this.restore = null;
                    return result;
                }
            }), timeoutNanos, "completing STOMP reconnect");

            if (!connected) {
                connection.disconnect();
            }
        } catch (RuntimeException error) {
            connection.disconnect();
            throw error;
        } finally {
            synchronized (subscriptionLock) {
                this.restore = null;
            }
        }
    }

    /**
     * Replays the snapshot on the replacement connection, skipping what has been unsubscribed.
     *
     * <p>A subscription can be given up at any point of this loop. One that goes before its
     * SUBSCRIBE is sent is not sent. One that goes while the SUBSCRIBE is on the wire is
     * undone here, because by then only this loop knows the server ever received it. Both cases
     * would otherwise leave a subscription the caller has already dropped delivering messages
     * for the rest of the connection's life.</p>
     */
    private void restoreSubscriptions(Restore restore, long timeoutNanos) {
        long deadline = System.nanoTime() + timeoutNanos;
        for (Subscription subscription : restore.subscriptions) {
            String subscriptionId = subscription.id();
            synchronized (subscriptionLock) {
                if (!restore.pending.remove(subscriptionId)
                        || subscriptionManager.get(subscriptionId) == null) {
                    continue;
                }
                restore.inFlight.add(subscriptionId);
            }

            await(restore.connection.subscribe(
                    subscription.destination().path(),
                    subscription.stompHeaders().toMap(),
                    subscription.framesHandler()
            ), remaining(deadline), "restoring STOMP subscriptions");

            boolean cancelled;
            synchronized (subscriptionLock) {
                restore.inFlight.remove(subscriptionId);
                cancelled = restore.cancelled.remove(subscriptionId);
                if (!cancelled) {
                    restore.installed.add(subscriptionId);
                }
            }

            if (cancelled) {
                await(
                        restore.connection.unsubscribe(subscriptionId),
                        remaining(deadline),
                        "releasing a STOMP subscription cancelled during a restore"
                );
            }
        }
    }

    private static long remaining(long deadline) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
            throw new ClientException("Timed out while restoring STOMP subscriptions");
        }
        return remaining;
    }

    /** Waits on the dedicated reconnect thread and normalizes JDK future failures. */
    private static <T> T await(
            CompletableFuture<T> future,
            long timeoutNanos,
            String operation
    ) {
        try {
            return future.get(timeoutNanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ClientException("Interrupted while " + operation, error);
        } catch (TimeoutException error) {
            throw new ClientException("Timed out while " + operation, error);
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new ClientException("Failed while " + operation, cause == null ? error : cause);
        }
    }

    /**
     * Returns the connection messaging operations may use, or {@code null}.
     *
     * <p>This is the same condition {@link #isConnected()} reports, so a client that calls
     * itself disconnected never hands a dead connection to an operation. The socket can still
     * die immediately after this returns; a caller that must not lose a message reads the
     * result of the operation rather than this.</p>
     */
    private @Nullable StompConnection activeConnection() {
        StompConnection connection = this.connection;
        if (status.get() != Status.CONNECTED || connection == null || !connection.isConnected()) {
            return null;
        }
        return connection;
    }

    private void cancelReconnect() {
        RetryResult result = reconnectResult.getAndSet(null);
        if (result != null) {
            result.cancel();
        }
    }

    private boolean transitionToShuttingDown() {
        while (true) {
            Status current = status.get();
            if (current == Status.SHUTTING_DOWN || current == Status.SHUTDOWN) {
                return false;
            }
            if (status.compareAndSet(current, Status.SHUTTING_DOWN)) {
                return true;
            }
        }
    }

    /**
     * Drops the logical subscription and returns the connection its UNSUBSCRIBE belongs on.
     *
     * <p>The subscription is given up before the frame is even attempted, because waiting for
     * the server to confirm would leave a broken or already closed connection restoring it on
     * the next reconnect.</p>
     *
     * <p>A reconnect that is restoring right now works from a snapshot taken before this call,
     * so it is told about the removal as well. It skips a subscription it has not sent yet,
     * undoes one whose SUBSCRIBE is still on the wire, and hands back its own connection for one
     * it has already installed. That last case is why this returns a connection at all: the
     * client is still {@code CONNECTING}, so {@link #activeConnection()} would refuse to name
     * one and the restored subscription would survive on the server.</p>
     *
     * @return connection to send the UNSUBSCRIBE on, or {@code null} when there is none to send
     */
    private @Nullable StompConnection forget(String subscriptionId) {
        synchronized (subscriptionLock) {
            subscriptionManager.remove(subscriptionId);

            Restore current = this.restore;
            if (current == null) {
                return activeConnection();
            }
            if (current.pending.remove(subscriptionId)) {
                return activeConnection();
            }
            if (current.installed.remove(subscriptionId)) {
                return current.connection;
            }
            if (current.inFlight.contains(subscriptionId)) {
                current.cancelled.add(subscriptionId);
                return null;
            }
            return activeConnection();
        }
    }

    private static <T> CompletableFuture<T> notConnected() {
        return CompletableFuture.failedFuture(new ClientException("STOMP client is not connected"));
    }

    private static void notifyHandler(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException error) {
            log.warn("Titan client handler failed", error);
        }
    }

    /**
     * Bookkeeping for the subscription restore of one reconnect attempt.
     *
     * <p>Every identifier of the snapshot starts in {@code pending}, moves to {@code inFlight}
     * while its SUBSCRIBE is on the wire, and ends in {@code installed}. An unsubscribe that
     * arrives while one is in flight leaves it in {@code cancelled} instead, which is the
     * restore's instruction to undo it. All four sets are guarded by {@code subscriptionLock}.</p>
     */
    private static final class Restore {

        private final StompConnection connection;
        private final List<Subscription> subscriptions;
        private final Set<String> pending = new HashSet<>();
        private final Set<String> inFlight = new HashSet<>();
        private final Set<String> installed = new HashSet<>();
        private final Set<String> cancelled = new HashSet<>();

        private Restore(StompConnection connection, List<Subscription> subscriptions) {
            this.connection = connection;
            this.subscriptions = subscriptions;
            subscriptions.forEach(subscription -> pending.add(subscription.id()));
        }
    }
}
