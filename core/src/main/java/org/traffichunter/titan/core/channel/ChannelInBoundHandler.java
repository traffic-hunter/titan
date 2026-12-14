package org.traffichunter.titan.core.channel;

import org.checkerframework.checker.mustcall.qual.Owning;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * Handles channel events from transport I/O before they reach protocol or application code.
 *
 * <p>Implementations receive a chain context and may call the matching {@code spark*} method
 * to pass the event to the next inbound handler. A handler may stop forwarding an event,
 * but one that keeps a read buffer must retain and eventually
 * release it according to the buffer ownership policy.</p>
 *
 * <p>Callbacks run on the channel event loop and must not block. Asynchronous work should
 * preserve event order.</p>
 *
 * @author yun
 */
public interface ChannelInBoundHandler {

    default void sparkChannelConnecting(NetChannel channel, ChannelInBoundHandlerChain chain) {
    }

    default void sparkChannelAfterConnected(NetChannel channel, ChannelInBoundHandlerChain chain) {
    }

    /** Passes the read onward unchanged, so a handler that ignores reads never leaks the buffer. */
    default void sparkChannelRead(NetChannel channel, @Owning Buffer buffer, ChannelInBoundHandlerChain chain) {
        chain.sparkChannelRead(channel, buffer);
    }

    /** Passes a write-buffer state transition onward. This does not reserve write capacity. */
    default void sparkChannelWritabilityChanged(NetChannel channel, boolean writable, ChannelInBoundHandlerChain chain) {
        chain.sparkChannelWritabilityChanged(channel, writable);
    }

    default void sparkExceptionCaught(Throwable error, ChannelInBoundHandlerChain chain) {
    }
}
