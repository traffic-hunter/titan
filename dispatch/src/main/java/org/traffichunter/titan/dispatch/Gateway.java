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
package org.traffichunter.titan.dispatch;

import java.io.Closeable;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.message.Message;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.Handler;

/**
 * Puts messages into their destination queues.
 *
 * <p>{@link #sparkDispatch(Message)} runs the handler chain on the calling thread, and the chain
 * puts the message into its destination queue. A {@link Dispatcher} delivers from the queue
 * later. The returned future completes when the chain has finished. It does not wait for
 * subscribers to receive or acknowledge the message.</p>
 *
 * <p>This type is not part of Titan's stable API and can change in any release. The supported
 * way to run a server is {@code TitanBootstrap.run(String)} with {@code titan-env.yml}.</p>
 *
 * @author yungwang-o
 */
public interface Gateway extends Closeable {

    /** Returns a gateway that routes messages into the queues of the path finder. */
    static Gateway of(PathFinder pathFinder) {
        return new DefaultGateway(pathFinder);
    }

    /**
     * Configures the dispatch handler chain used by {@link #sparkDispatch(Message)}.
     *
     * <p>The gateway adds routing before it calls the callback, so handlers added here run
     * after the message is in its queue. Use them for backup, metrics, validation or
     * filtering. A handler that has to run before routing, such as admission control, goes in
     * with {@link DispatchHandlerChain#addFirst(DispatchChainHandler)}.</p>
     *
     * @param chainHandler callback that adds custom handlers to the chain
     * @return this gateway
     */
    @CanIgnoreReturnValue
    Gateway chainHandler(Handler<DispatchHandlerChain> chainHandler);

    /**
     * Runs the handler chain for one message.
     *
     * <p>The returned future completes with {@code null}. Only its completion means
     * anything.</p>
     *
     * <p>A message to a pattern goes to the matching queues, as in
     * {@link #sparkDispatch(Message, Collection)} without subscribed destinations.</p>
     */
    CompletableFuture<@Nullable Void> sparkDispatch(Message message);

    /**
     * Sends a message to every destination of its group that its pattern matches. The handler
     * chain runs once for each of them, with a message that names that destination.
     *
     * <p>The destinations are those that have a queue and the subscribed ones. A subscribed
     * destination may have no queue yet, since the first message to it creates the queue.</p>
     *
     * <p>The returned future fails only when every destination failed, with the failure of the
     * first. A message that no destination matches is dropped, and the future completes.</p>
     *
     * @param message    message whose destination is a pattern
     * @param subscribed destinations in the message's group that the pattern matches and that
     *                   have a subscriber
     */
    CompletableFuture<@Nullable Void> sparkDispatch(Message message, Collection<Destination> subscribed);

    boolean isOpen();

    boolean isClosed();

    /** Stops admitting messages. */
    @Override
    void close();
}
