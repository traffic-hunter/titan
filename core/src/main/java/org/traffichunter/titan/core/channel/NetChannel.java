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
package org.traffichunter.titan.core.channel;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.traffichunter.titan.core.util.concurrent.ChannelPromise;
import org.traffichunter.titan.core.util.buffer.Buffer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Client-side or accepted server-side network connection.
 *
 * <p>{@code NetChannel} is the pipeline-facing data channel. It initiates connections and
 * sends outbound data through its owning {@link IOEventLoop}. Raw reads, flushes, and selector
 * operations remain behind {@link Internal}. Server transports also use this type for accepted
 * child connections after the listening {@link NetServerChannel} accepts them.</p>
 *
 * @author yun
 */
public interface NetChannel extends Channel {

    static NetChannel open(ChannelHandShakeEventListener initializer) throws IOException {
        return new NewIONetChannel(initializer);
    }

    @Override
    <T> NetChannel setOption(SocketOption<T> option, T value);

    ChannelPromise connect(String host, int port, long timeOut, TimeUnit timeUnit);

    /**
     * Returns raw transport operations for use inside Titan.
     *
     * <p>Internal operations bypass the channel pipeline. They are used by I/O event loops,
     * pipeline terminals, and protocol handlers that already hold transport-ready bytes, such
     * as an encoded WebSocket frame or encrypted TLS record. Bypassing the pipeline does not
     * imply synchronous execution; scheduling is a separate concern.</p>
     */
    Internal internal();

    /**
     * Starts or completes a non-blocking socket connection.
     */
    @CanIgnoreReturnValue
    ChannelPromise connect(InetSocketAddress remote, long timeOut, TimeUnit timeUnit);

    @CanIgnoreReturnValue
    ChannelPromise disconnect();

    @CanIgnoreReturnValue
    ChannelPromise write(@Owning Buffer buffer);

    /**
     * Queues the buffer and attempts to write queued bytes to the socket.
     *
     * <p>The promise completes once the socket has taken every byte, or fails if the write is
     * refused, dropped by an outbound handler, or still pending when the channel closes.</p>
     */
    @CanIgnoreReturnValue
    ChannelPromise writeAndFlush(@Owning Buffer buffer);

    boolean isConnected();

    boolean isWritable();

    /**
     * Raw transport operations that bypass the inbound and outbound channel pipelines.
     *
     * <p>Callers must invoke these operations from the right channel execution context.
     * A returned value or normal method completion only means that the transport operation was
     * attempted or queued; it does not mean that network I/O has completed.</p>
     */
    interface Internal {

        /**
         * Reads raw bytes from the underlying transport.
         */
        int read(Buffer buffer);

        /**
         * Queues transport-ready bytes without entering the outbound pipeline.
         *
         * <p>Takes ownership of the buffer on every path, including a refused write. The promise
         * completes once the socket has taken every byte.</p>
         */
        void write(@Owning Buffer buffer, ChannelPromise promise);

        /**
         * Queues one request made of several transport-ready buffers, admitted whole or not at
         * all. Ownership and completion follow {@link #write(Buffer, ChannelPromise)}.
         */
        void write(List<Buffer> buffers, ChannelPromise promise);

        /**
         * Queues transport-ready bytes and attempts to flush them without entering the pipeline.
         */
        void writeAndFlush(@Owning Buffer buffer, ChannelPromise promise);

        /**
         * Attempts to flush queued raw bytes to the underlying transport.
         */
        void flush();

        /**
         * Schedules a write-buffer writability transition through the inbound handler chain.
         * This is independent of selector write interest. Handlers must recheck writability
         * before submitting a write; the event does not reserve capacity.
         */
        void onWritabilityChanged(boolean isWritable);

        /**
         * Completes a pending non-blocking connection on the underlying transport.
         */
        boolean finishConnect() throws IOException;
    }
}
