package org.traffichunter.titan.core.channel.stomp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscription;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscriptions;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.concurrent.EventExecutorService;
import org.traffichunter.titan.core.util.concurrent.Promise;

/**
 * @author yun
 */
class StompServerHandlerImplSubscribeTest {

    private final StompServerSubscriptions subscriptions = new StompServerSubscriptions();
    private StompServerHandlerImpl handler;
    private StompClientChannel client;

    @BeforeEach
    void setUp() {
        StompServerChannel server = mock(StompServerChannel.class);
        when(server.option()).thenReturn(StompServerOption.builder().build());
        when(server.subscriptions()).thenReturn(subscriptions);
        handler = new StompServerHandlerImpl(server);

        client = mock(StompClientChannel.class);
        when(client.session()).thenReturn("session-1");
        when(client.isConnected()).thenReturn(true);
        EventExecutorService executor = mock(EventExecutorService.class);
        when(executor.inEventLoop()).thenReturn(true);
        when(client.send(any(StompFrame.class))).thenAnswer(invocation ->
                Promise.<StompFrame>newPromise(executor).success(invocation.getArgument(0)));
    }

    @Test
    void subscribe_with_group_header_registers_grouped_subscription() {
        handler.handle(subscribe("market"), client);

        StompServerSubscription subscription = subscriptions.find(client, "sub-1");
        assertThat(subscription).isNotNull();
        assertThat(subscription.getGroup()).isEqualTo("market");
        verify(client, never()).close();
    }

    @Test
    void subscribe_without_group_header_lands_in_default_group() {
        handler.handle(subscribe(null), client);

        StompServerSubscription subscription = subscriptions.find(client, "sub-1");
        assertThat(subscription).isNotNull();
        assertThat(subscription.getGroup()).isEqualTo(DestinationGroups.DEFAULT);
    }

    @Test
    void subscribe_with_invalid_group_is_rejected_with_error_frame() {
        handler.handle(subscribe("bad name"), client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(sent.getValue().getHeader(Elements.MESSAGE)).isEqualTo("3000 Invalid SUBSCRIBE");
        verify(client).close();
        assertThat(subscriptions.size()).isZero();
    }

    @Test
    void error_frame_carries_the_receipt_id_of_the_rejected_frame() {
        StompFrame request = subscribe("bad name");
        request.addHeader(Elements.RECEIPT, "receipt-7");

        handler.handle(request, client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(sent.getValue().getHeader(Elements.RECEIPT_ID)).isEqualTo("receipt-7");
        verify(client).close();
    }

    @Test
    void subscribe_over_the_client_limit_is_rejected_with_error_frame() {
        StompServerChannel server = mock(StompServerChannel.class);
        when(server.option()).thenReturn(StompServerOption.builder().maxSubscriptionsByClient(1).build());
        when(server.subscriptions()).thenReturn(subscriptions);
        StompServerHandlerImpl limited = new StompServerHandlerImpl(server);

        limited.handle(subscribe(null, "sub-1"), client);
        limited.handle(subscribe(null, "sub-2"), client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client).send(sent.capture());
        assertThat(sent.getValue().getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(sent.getValue().getHeader(Elements.MESSAGE)).isEqualTo("3001 Too many subscriptions");
        verify(client).close();
        assertThat(subscriptions.find(client, "sub-2")).isNull();
        assertThat(subscriptions.size()).isEqualTo(1);
    }

    private static StompFrame subscribe(String group) {
        return subscribe(group, "sub-1");
    }

    private static StompFrame subscribe(String group, String id) {
        StompFrame frame = StompFrame.create(StompHeaders.create(), StompCommand.SUBSCRIBE);
        frame.addHeader(Elements.DESTINATION, "/topic/price");
        frame.addHeader(Elements.ID, id);
        if (group != null) {
            frame.addHeader(Elements.GROUP, group);
        }
        return frame;
    }
}
