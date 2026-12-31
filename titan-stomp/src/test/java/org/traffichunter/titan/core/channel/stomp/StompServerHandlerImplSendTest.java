package org.traffichunter.titan.core.channel.stomp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscriptions;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.util.concurrent.EventExecutorService;
import org.traffichunter.titan.core.util.concurrent.Promise;

/**
 * Covers the SEND handler a server uses without the dispatch module.
 *
 * @author yun
 */
class StompServerHandlerImplSendTest {

    private StompServerHandlerImpl handler;
    private StompClientChannel client;

    @BeforeEach
    void setUp() {
        StompServerChannel server = mock(StompServerChannel.class);
        when(server.option()).thenReturn(StompServerOption.builder().build());
        when(server.subscriptions()).thenReturn(new StompServerSubscriptions());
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
    void send_to_a_pattern_reaches_the_subscribed_destinations_it_matches() {
        handler.handle(frame(StompCommand.SUBSCRIBE, "/topic/kr", "kr"), client);
        handler.handle(frame(StompCommand.SUBSCRIBE, "/topic/us", "us"), client);
        handler.handle(frame(StompCommand.SUBSCRIBE, "/topic/kr/seoul", "seoul"), client);

        handler.handle(frame(StompCommand.SEND, "/topic/*", null), client);

        ArgumentCaptor<StompFrame> sent = ArgumentCaptor.forClass(StompFrame.class);
        verify(client, times(2)).send(sent.capture());
        List<StompFrame> messages = sent.getAllValues();
        assertThat(messages).extracting(StompFrame::getCommand).containsOnly(StompCommand.MESSAGE);
        assertThat(messages).extracting(message -> message.getHeader(Elements.DESTINATION))
                .containsExactlyInAnyOrder("/topic/kr", "/topic/us");
    }

    private static StompFrame frame(StompCommand command, String destination, String id) {
        StompFrame frame = StompFrame.create(StompHeaders.create(), command);
        frame.addHeader(Elements.DESTINATION, destination);
        if (id != null) {
            frame.addHeader(Elements.ID, id);
        }
        return frame;
    }
}
