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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.codec.stomp.*;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.IdGenerator;
import org.traffichunter.titan.core.util.secure.auth.authentication.UsernamePasswordCredentials;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.traffichunter.titan.core.codec.stomp.StompFrame.create;
import static org.traffichunter.titan.core.codec.stomp.StompFrame.formatString;
import static org.traffichunter.titan.core.codec.stomp.StompVersion.STOMP_1_0;

public final class StompServerHandlerImpl implements StompServerHandler {

    private static final Logger log = LoggerFactory.getLogger(StompServerHandlerImpl.class);

    private final StompServerHandlerContext context;

    private Handler<StompServerEvent> receivedFrameHandler = event -> {};
    private StompServerCommandHandler connectHandler = new DefaultStompServerHandlers.DefaultConnectHandler();
    private StompServerCommandHandler disconnectHandler = new DefaultStompServerHandlers.DefaultDisconnectHandler();
    private StompServerCommandHandler subscribeHandler = new DefaultStompServerHandlers.DefaultSubscribeHandler();
    private StompServerCommandHandler unsubscribeHandler = new DefaultStompServerHandlers.DefaultUnsubscribeHandler();
    private StompServerCommandHandler sendHandler = new DefaultStompServerHandlers.DefaultSendHandler();
    private StompServerCommandHandler ackHandler = new DefaultStompServerHandlers.DefaultAckHandler();
    private StompServerCommandHandler nackHandler = new DefaultStompServerHandlers.DefaultNackHandler();
    private StompServerCommandHandler beginHandler = new DefaultStompServerHandlers.DefaultBeginHandler();
    private StompServerCommandHandler abortHandler = new DefaultStompServerHandlers.DefaultAbortHandler();
    private StompServerCommandHandler commitHandler = new DefaultStompServerHandlers.DefaultCommitHandler();
    private StompServerCommandHandler pingHandler = new DefaultStompServerHandlers.DefaultPingHandler();

    public StompServerHandlerImpl(final StompServerChannel serverConnection) {
        this(serverConnection, StompProtocolMetrics.processWide());
    }

    StompServerHandlerImpl(final StompServerChannel serverConnection, final StompProtocolMetrics metrics) {
        this.context = new StompServerHandlerContext(serverConnection, serverConnection.option().authentication(), metrics);
    }

    @Override
    public void handle(final StompFrame frame, final StompClientChannel connection) {
        if (frame == StompFrame.ERR_STOMP_FRAME) {
            log.warn("Rejected invalid STOMP frame. session={}", connection.session());
            context.sendErrorAndClose(frame, StompErrorCode.INVALID_FRAME.frame("The frame could not be parsed."), connection);
            return;
        }
        if (validateConnect(frame, connection, context)) {
            return;
        }

        connection.setLastActivatedAt();
        StompServerEvent event = new StompServerEvent(frame, connection);
        receivedFrameHandler.handle(event);

        switch (frame.getCommand()) {
            case STOMP, CONNECT -> connectHandler.handle(event, context);
            case DISCONNECT -> disconnectHandler.handle(event, context);
            case SUBSCRIBE -> subscribeHandler.handle(event, context);
            case UNSUBSCRIBE -> unsubscribeHandler.handle(event, context);
            case ACK -> ackHandler.handle(event, context);
            case NACK -> nackHandler.handle(event, context);
            case BEGIN -> beginHandler.handle(event, context);
            case ABORT -> abortHandler.handle(event, context);
            case COMMIT -> commitHandler.handle(event, context);
            case SEND -> sendHandler.handle(event, context);
            case PING -> pingHandler.handle(event, context);
            default -> {
                log.warn("Rejected server-only STOMP command. session={}, command={}", connection.session(), frame.getCommand());
                context.sendErrorAndClose(frame,
                        StompErrorCode.INVALID_FRAME.frame("A client cannot send " + frame.getCommand() + "."), connection);
            }
        }
    }

    @Override
    public StompServerHandler receivedFrameHandler(Handler<StompServerEvent> handler) {
        this.receivedFrameHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler connectHandler(StompServerCommandHandler handler) {
        this.connectHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler disconnectHandler(StompServerCommandHandler handler) {
        this.disconnectHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler subscribeHandler(StompServerCommandHandler handler) {
        this.subscribeHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler unsubscribeHandler(StompServerCommandHandler handler) {
        this.unsubscribeHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler sendHandler(StompServerCommandHandler handler) {
        this.sendHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler ackHandler(StompServerCommandHandler handler) {
        this.ackHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler nackHandler(StompServerCommandHandler handler) {
        this.nackHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler beginHandler(StompServerCommandHandler handler) {
        this.beginHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler abortHandler(StompServerCommandHandler handler) {
        this.abortHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler commitHandler(StompServerCommandHandler handler) {
        this.commitHandler = handler;
        return this;
    }

    @Override
    public StompServerHandler pingHandler(StompServerCommandHandler handler) {
        this.pingHandler = handler;
        return this;
    }

    private static boolean validateConnect(
            StompFrame frame,
            StompClientChannel connection,
            StompServerHandlerContext context
    ) {
        StompCommand command = frame.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            if (connection.isConnected()) {
                log.warn("Rejected STOMP CONNECT on a connected session. session={}", connection.session());
                context.sendErrorAndClose(frame, StompErrorCode.ALREADY_CONNECTED.frame("CONNECT was already accepted on this connection."), connection);
                return true;
            }
        } else if (!connection.isConnected()) {
            // A heart-beat EOL before CONNECT carries nothing to reject.
            if (command == StompCommand.PING) {
                return true;
            }
            log.warn("Rejected STOMP frame before CONNECT. session={}, command={}", connection.session(), command);
            context.sendErrorAndClose(frame, StompErrorCode.NOT_CONNECTED.frame("CONNECT must be the first frame."), connection);
            return true;
        }
        return false;
    }

    private static final class DefaultStompServerHandlers {

        private DefaultStompServerHandlers() { }

        static final class DefaultConnectHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String accept = Optional.ofNullable(sf.getHeader(StompHeaders.Elements.ACCEPT_VERSION))
                        .orElse(STOMP_1_0.getVersion());

                // accept-version lists every version the client speaks, e.g. "1.2,1.1,1.0".
                if (Arrays.stream(accept.split(",")).map(String::trim).noneMatch(sc.version()::equals)) {
                    log.warn(
                            "Rejected STOMP CONNECT due to version mismatch. session={}, clientVersion={}, serverVersion={}",
                            sc.session(),
                            accept,
                            sc.version()
                    );
                    StompFrame error = StompErrorCode.UNSUPPORTED_VERSION.frame(
                            formatString("Server speaks STOMP {}, client accepts {}", sc.version(), accept));
                    error.addHeader(StompHeaders.Elements.VERSION, sc.version());
                    context.sendErrorAndClose(sf, error, sc);
                    return;
                }

                // A missing header counts as an empty value, which no configured user has.
                String login = Optional.ofNullable(sf.getHeader(StompHeaders.Elements.LOGIN)).orElse("");
                String passcode = Optional.ofNullable(sf.getHeader(StompHeaders.Elements.PASSCODE)).orElse("");
                if (!context.authentication().authenticate(new UsernamePasswordCredentials(login, passcode))) {
                    log.warn("Rejected STOMP CONNECT due to failed authentication. session={}, login={}", sc.session(), login);
                    context.sendErrorAndClose(sf,
                            StompErrorCode.AUTHENTICATION_FAILED.frame("The login or passcode is wrong."), sc);
                    return;
                }

                String heartbeat = Optional.ofNullable(sf.getHeader(StompHeaders.Elements.HEART_BEAT))
                        .orElse(StompFrame.HeartBeat.ZERO.value());
                // Negotiate against, and advertise, what this server was configured with.
                StompFrame.HeartBeat offered = StompFrame.HeartBeat.create(
                        sc.option().heartbeatX(),
                        sc.option().heartbeatY()
                );
                StompFrame.HeartBeat requested = StompFrame.HeartBeat.doParse(heartbeat);
                long ping = StompFrame.HeartBeat.computePingClientToServer(offered, requested);
                long pong = StompFrame.HeartBeat.computePongServerToClient(offered, requested);

                sc.setHeartbeat(ping, pong, () -> sc.send(StompFrame.PING));

                StompFrame frame = create(StompHeaders.create(), StompCommand.CONNECTED);
                frame.addHeader(StompHeaders.Elements.SESSION, sc.session());
                frame.addHeader(StompHeaders.Elements.VERSION, sc.version());
                frame.addHeader(StompHeaders.Elements.SERVER, context.option().serverName());
                frame.addHeader(StompHeaders.Elements.HEART_BEAT, offered.value());
                sc.send(frame);
                log.info(
                        "Accepted STOMP CONNECT. session={}, version={}, heartbeat={}",
                        sc.session(),
                        sc.version(),
                        heartbeat
                );

                context.receipt(sf, sc);
            }
        }

        static final class DefaultDisconnectHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                context.receipt(event.frame(), event.connection());
                context.serverConnection().cleanUp(event.connection());
                event.connection().close();
            }
        }

        static final class DefaultSubscribeHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String destination = sf.getHeader(StompHeaders.Elements.DESTINATION);
                String group = sf.getHeader(StompHeaders.Elements.GROUP);
                String id = sf.getHeader(StompHeaders.Elements.ID);
                String ack = sf.getHeader(StompHeaders.Elements.ACK);
                if (ack == null) {
                    ack = StompFrame.AckMode.AUTO;
                }

                if (id == null || destination == null) {
                    log.warn(
                            "Failed to subscribe due to invalid headers. session={}, destination={}, id={}",
                            sc.session(),
                            destination,
                            id
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_SUBSCRIBE.frame(formatString("Failed to subscribe destination = {}",
                            destination == null ? "null" : destination)), sc);
                    return;
                }

                int maxSubscriptions = context.option().maxSubscriptionsByClient();
                if (context.serverConnection().subscriptions().count(sc) >= maxSubscriptions) {
                    log.warn(
                            "Failed to subscribe due to subscription limit. session={}, destination={}, limit={}",
                            sc.session(),
                            destination,
                            maxSubscriptions
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.TOO_MANY_SUBSCRIPTIONS.frame(formatString("A client can hold at most {} subscriptions", maxSubscriptions)), sc);
                    return;
                }

                StompServerSubscription subscription;
                try {
                    subscription = StompServerSubscription.builder()
                            .id(id)
                            .ackMode(ack)
                            .group(group)
                            .destination(Destination.create(destination))
                            .connection(sc)
                            .build();
                } catch (IllegalArgumentException e) {
                    log.warn(
                            "Failed to subscribe due to malformed headers. session={}, group={}, destination={}, id={}",
                            sc.session(),
                            group,
                            destination,
                            id
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_SUBSCRIBE.frame(e.getMessage()), sc);
                    return;
                }

                boolean registered = context.serverConnection().subscriptions().register(subscription);
                if (!registered) {
                    log.warn(
                            "Failed to subscribe due to duplicate subscription id. session={}, destination={}, id={}",
                            sc.session(),
                            destination,
                            id
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.DUPLICATE_SUBSCRIPTION.frame(formatString("Subscription id {} is already in use", id)), sc);
                    return;
                }
                log.info(
                        "Subscribed session. session={}, group={}, destination={}, subscriptionId={}, ack={}",
                        sc.session(),
                        subscription.getGroup(),
                        destination,
                        id,
                        ack
                );

                context.receipt(sf, sc);
            }
        }

        static final class DefaultUnsubscribeHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String id = sf.getHeader(StompHeaders.Elements.ID);
                if (id == null) {
                    log.warn(
                            "Failed to unsubscribe due to missing id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_UNSUBSCRIBE.frame("Wrong unsubscribe id, Id is required."), sc);
                    return;
                }

                StompServerSubscription subscription = context.serverConnection().subscriptions().unregister(sc, id);
                if (subscription == null) {
                    log.warn(
                            "Failed to unsubscribe due to unknown subscription id. session={}, id={}",
                            sc.session(),
                            id
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.UNKNOWN_SUBSCRIPTION.frame(formatString("No subscription with id {}", id)), sc);
                    return;
                }
                log.info(
                        "Unsubscribed session. session={}, subscriptionId={}, destination={}",
                        sc.session(),
                        id,
                        subscription.destination().path()
                );

                context.receipt(sf, sc);
            }
        }

        static final class DefaultSendHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();
                String destination = sf.getHeader(StompHeaders.Elements.DESTINATION);
                if (destination == null) {
                    log.warn(
                            "Failed to send due to missing destination. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_SEND.frame("Wrong send destination id, Id is required."), sc);
                    return;
                }

                String group;
                Destination dest;
                try {
                    group = DestinationGroups.normalize(sf.getHeader(StompHeaders.Elements.GROUP));
                    dest = Destination.create(destination);
                } catch (IllegalArgumentException e) {
                    log.warn(
                            "Failed to send due to malformed headers. session={}, destination={}",
                            sc.session(),
                            destination
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_SEND.frame(e.getMessage()), sc);
                    return;
                }
                StompServerSubscriptions subscriptions = context.serverConnection().subscriptions();
                List<Destination> targets = dest.isPattern()
                        ? subscriptions.findDestinations(group, dest)
                        : List.of(dest);

                int found = 0;
                int success = 0;
                for (Destination target : targets) {
                    for (StompServerSubscription subscription : subscriptions.findByDestination(group, target)) {
                        found++;
                        try {
                            StompFrame messageFrame = create(StompHeaders.create(), StompCommand.MESSAGE, sf.body());
                            messageFrame.addHeader(StompHeaders.Elements.DESTINATION, target.path());
                            messageFrame.addHeader(StompHeaders.Elements.SUBSCRIPTION, subscription.id());
                            messageFrame.addHeader(StompHeaders.Elements.MESSAGE_ID, IdGenerator.uuid());
                            if (!DestinationGroups.isDefault(group)) {
                                messageFrame.addHeader(StompHeaders.Elements.GROUP, group);
                            }

                            String contentType = sf.getHeader(StompHeaders.Elements.CONTENT_TYPE);
                            if (contentType != null) {
                                messageFrame.addHeader(StompHeaders.Elements.CONTENT_TYPE, contentType);
                            }

                            subscription.getConnection().send(messageFrame);
                            success++;
                        } catch (Exception e) {
                            log.error(
                                    "Failed to fanout STOMP message. producerSession={}, consumerSession={}, destination={}",
                                    sc.session(),
                                    subscription.getConnection().session(),
                                    target.path(),
                                    e
                            );
                        }
                    }
                }

                if (found == 0) {
                    if (context.option().sendErrorOnNoSubscriptions()) {
                        log.warn(
                                "Failed to send due to no subscriptions. session={}, destination={}",
                                sc.session(),
                                destination
                        );
                        context.sendErrorAndClose(sf, StompErrorCode.NO_SUBSCRIPTIONS.frame(formatString("No subscriptions found for destination = {}", destination)), sc);
                    }
                    return;
                }

                if (success == 0) {
                    log.warn(
                            "Failed to send because all deliveries failed. session={}, destination={}",
                            sc.session(),
                            destination
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.DISPATCH_FAILED.frame(formatString("Failed to send destination = {}", destination)), sc);
                    return;
                }

                context.receipt(sf, sc);
            }
        }

        static final class DefaultAckHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String id = sf.getHeader(StompHeaders.Elements.ID);
                if (id == null) {
                    log.warn(
                            "Failed to ACK due to missing id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_ACK.frame("Wrong ack id, Id is required."), sc);
                    return;
                }

                String txId = sf.getHeader(StompHeaders.Elements.TRANSACTION);
                if (txId != null) {
                    Transaction transaction = Transactions.getInstance().getTransaction(sc, txId);
                    if (transaction == null) {
                        log.warn(
                                "Failed to ACK due to unknown transaction. session={}, txId={}",
                                sc.session(),
                                txId
                        );
                        context.sendErrorAndClose(sf, StompErrorCode.UNKNOWN_TRANSACTION.frame(formatString("Unknown transaction id = {}", txId)), sc);
                        return;
                    }

                    transaction.addFrame(sf);
                    context.receipt(sf, sc);
                    return;
                }

                context.receipt(sf, sc);
            }
        }

        static final class DefaultNackHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String id = sf.getHeader(StompHeaders.Elements.ID);
                if (id == null) {
                    log.warn(
                            "Failed to NACK due to missing id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_ACK.frame("Wrong nack id, Id is required."), sc);
                    return;
                }

                String txId = sf.getHeader(StompHeaders.Elements.TRANSACTION);
                if (txId != null) {
                    Transaction transaction = Transactions.getInstance().getTransaction(sc, txId);
                    if (transaction == null) {
                        log.warn(
                                "Failed to NACK due to unknown transaction. session={}, txId={}",
                                sc.session(),
                                txId
                        );
                        context.sendErrorAndClose(sf, StompErrorCode.UNKNOWN_TRANSACTION.frame(formatString("Unknown transaction id = {}", txId)), sc);
                        return;
                    }

                    transaction.addFrame(sf);
                    context.receipt(sf, sc);
                    return;
                }

                context.receipt(sf, sc);
            }
        }

        static final class DefaultBeginHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String txId = sf.getHeader(StompHeaders.Elements.TRANSACTION);
                if (txId == null) {
                    log.warn(
                            "Failed to BEGIN due to missing transaction id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_TRANSACTION.frame("Transaction id is required."), sc);
                    return;
                }

                if (!Transactions.getInstance().registerTransaction(sc, txId)) {
                    log.warn(
                            "Failed to BEGIN due to duplicate transaction id. session={}, txId={}",
                            sc.session(),
                            txId
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.DUPLICATE_TRANSACTION.frame(formatString("Transaction id = {}", txId)), sc);
                    return;
                }

                context.receipt(sf, sc);
            }
        }

        static final class DefaultAbortHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();

                String txId = sf.getHeader(StompHeaders.Elements.TRANSACTION);
                if (txId == null) {
                    log.warn(
                            "Failed to ABORT due to missing transaction id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_TRANSACTION.frame("Transaction id is required."), sc);
                    return;
                }

                if (!Transactions.getInstance().removeTransaction(sc, txId)) {
                    log.warn(
                            "Failed to ABORT due to unknown transaction id. session={}, txId={}",
                            sc.session(),
                            txId
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.UNKNOWN_TRANSACTION.frame(formatString("Unknown transaction id = {}", txId)), sc);
                    return;
                }

                context.receipt(sf, sc);
            }
        }

        static final class DefaultCommitHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
                StompFrame sf = event.frame();
                StompClientChannel sc = event.connection();
                String txId = sf.getHeader(StompHeaders.Elements.TRANSACTION);
                if (txId == null) {
                    log.warn(
                            "Failed to COMMIT due to missing transaction id. session={}",
                            sc.session()
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.INVALID_TRANSACTION.frame("Transaction id is required."), sc);
                    return;
                }

                Transaction transaction = Transactions.getInstance().getTransaction(sc, txId);
                if (transaction == null) {
                    log.warn(
                            "Failed to COMMIT due to unknown transaction id. session={}, txId={}",
                            sc.session(),
                            txId
                    );
                    context.sendErrorAndClose(sf, StompErrorCode.UNKNOWN_TRANSACTION.frame(formatString("Unknown transaction id = {}", txId)), sc);
                    return;
                }

                StompServerCommandHandler sendHandler = new DefaultSendHandler();
                for (StompFrame frame : transaction.getFrames()) {
                    if (frame.getCommand() == StompCommand.SEND) {
                        sendHandler.handle(new StompServerEvent(frame, sc), context);
                    }
                }

                transaction.clear();
                Transactions.getInstance().removeTransaction(sc, txId);
                context.receipt(sf, sc);
            }
        }

        public static final class DefaultPingHandler implements StompServerCommandHandler {
            @Override
            public void handle(StompServerEvent event, StompServerHandlerContext context) {
            }
        }
    }
}
