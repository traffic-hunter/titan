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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscriptions;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.transport.stomp.option.StompSessionOption;
import org.traffichunter.titan.core.util.secure.auth.authentication.Authentication;
import org.traffichunter.titan.core.util.concurrent.EventExecutorService;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * @author yun
 */
class StompConnectGateTest {

    private static final Authentication USERS = new StompUserAuthentication(Map.of("app", "app-secret"));

    private final StompServerSubscriptions subscriptions = new StompServerSubscriptions();
    private final Meters meters = new Meters();
    private final StompProtocolMetrics metrics = new StompProtocolMetrics(meters);
    private StompClientChannel client;

    @BeforeEach
    void setUp() {
        client = mock(StompClientChannel.class);
        when(client.session()).thenReturn("session-1");
        EventExecutorService executor = mock(EventExecutorService.class);
        when(executor.inEventLoop()).thenReturn(true);
        when(client.send(any(StompFrame.class))).thenAnswer(invocation ->
                Promise.<StompFrame>newPromise(executor).success(invocation.getArgument(0)));
    }

    @Test
    void reject_send_before_connect() {
        StompFrame send = frame(StompCommand.SEND);
        send.addHeader(Elements.DESTINATION, "/topic/a");

        handler().handle(send, client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).startsWith("2000 ");
        verify(client).close();
    }

    @Test
    void reject_subscribe_before_connect() {
        StompFrame subscribe = frame(StompCommand.SUBSCRIBE);
        subscribe.addHeader(Elements.ID, "0");
        subscribe.addHeader(Elements.DESTINATION, "/topic/a");

        handler().handle(subscribe, client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).startsWith("2000 ");
        assertThat(subscriptions.size()).isZero();
        verify(client).close();
    }

    @Test
    void ignore_heartbeat_before_connect() {
        handler().handle(StompFrame.PING, client);

        verify(client, never()).send(any(StompFrame.class));
        verify(client, never()).close();
    }

    @Test
    void reject_second_connect() {
        when(client.isConnected()).thenReturn(true);
        StompFrame connect = frame(StompCommand.CONNECT);
        connect.addHeader(Elements.ACCEPT_VERSION, "1.2");

        handler().handle(connect, client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).startsWith("2001 ");
        verify(client).close();
    }

    @Test
    void accept_connect_with_a_configured_login_and_passcode() {
        when(client.version()).thenReturn("1.2");
        when(client.option()).thenReturn(StompSessionOption.builder().build());

        handler(USERS).handle(connect("app", "app-secret"), client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getCommand()).isEqualTo(StompCommand.CONNECTED);
        verify(client, never()).close();
    }

    @Test
    void connected_frame_carries_the_configured_server_name() {
        when(client.version()).thenReturn("1.2");
        when(client.option()).thenReturn(StompSessionOption.builder().build());
        StompServerChannel server = mock(StompServerChannel.class);
        when(server.option()).thenReturn(StompServerOption.builder().serverName("edge-1").build());
        when(server.subscriptions()).thenReturn(subscriptions);

        new StompServerHandlerImpl(server, metrics).handle(connect("app", "app-secret"), client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getHeader(Elements.SERVER)).isEqualTo("edge-1");
    }

    @ParameterizedTest
    @CsvSource(value = {"app,wrong", "nobody,app-secret", "app,NULL", "NULL,app-secret", "NULL,NULL"}, nullValues = "NULL")
    void reject_connect_that_fails_authentication(String login, String passcode) {
        when(client.version()).thenReturn("1.2");

        handler(USERS).handle(connect(login, passcode), client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).isEqualTo("2004 Authentication failed");
        verify(client, never()).setHeartbeat(anyLong(), anyLong(), any());
        verify(client).close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void answer_an_invalid_frame_with_invalid_frame_error(boolean connected) {
        when(client.isConnected()).thenReturn(connected);

        handler().handle(StompFrame.ERR_STOMP_FRAME, client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).startsWith("2101 ");
        verify(client).close();
    }

    @Test
    void answer_a_server_only_command_with_invalid_frame_error() {
        when(client.isConnected()).thenReturn(true);

        handler().handle(frame(StompCommand.MESSAGE), client);

        assertThat(sentFrame().getHeader(Elements.MESSAGE)).isEqualTo("2101 Invalid frame");
        verify(client).close();
    }

    @Test
    void count_each_error_sent_by_its_code() {
        StompServerHandlerImpl handler = handler();
        handler.handle(frame(StompCommand.SEND), client);
        handler.handle(StompFrame.ERR_STOMP_FRAME, client);
        handler.handle(StompFrame.ERR_STOMP_FRAME, client);
        handler.sendHandler((event, context) -> context.sendErrorAndClose(
                event.frame(), StompFrame.errorFrame("Custom", "no Titan code"), event.connection()));
        when(client.isConnected()).thenReturn(true);
        handler.handle(frame(StompCommand.SEND), client);

        assertThat(errorsSent("not_connected")).isOne();
        assertThat(errorsSent("invalid_frame")).isEqualTo(2);
        assertThat(errorsSent(StompProtocolMetrics.OTHER)).isOne();
        assertThat(errorsSent("too_many_subscriptions")).isZero();
    }

    private StompServerHandlerImpl handler() {
        return handler(StompServerOption.NO_AUTHENTICATION);
    }

    private StompServerHandlerImpl handler(Authentication authentication) {
        StompServerChannel server = mock(StompServerChannel.class);
        when(server.option()).thenReturn(StompServerOption.builder().authentication(authentication).build());
        when(server.subscriptions()).thenReturn(subscriptions);
        return new StompServerHandlerImpl(server, metrics);
    }

    private StompFrame sentFrame() {
        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getCommand()).isEqualTo(StompCommand.ERROR);
        return sent.getValue();
    }

    private static StompFrame connect(String login, String passcode) {
        StompFrame connect = frame(StompCommand.CONNECT);
        connect.addHeader(Elements.ACCEPT_VERSION, "1.2");
        if (login != null) {
            connect.addHeader(Elements.LOGIN, login);
        }
        if (passcode != null) {
            connect.addHeader(Elements.PASSCODE, passcode);
        }
        return connect;
    }

    private static StompFrame frame(StompCommand command) {
        return StompFrame.create(StompHeaders.create(), command);
    }

    private long errorsSent(String reason) {
        return meters.meters().stream()
                .filter(meter -> meter.id().equals("titan.stomp.error.sent{reason=" + reason + "}"))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
