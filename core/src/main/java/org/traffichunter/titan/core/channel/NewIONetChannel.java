/*
 * Copyright 2012 The Netty Project
 * Copyright 2025 traffic-hunter
 *
 * The connect0() success/finally cleanup pattern is based on Netty's
 * NioSocketChannel.doConnect(). Modified by traffic-hunter: uses Titan's channel,
 * event-loop registration, and error handling. See NOTICE.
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

import io.netty.buffer.ByteBuf;
import org.checkerframework.checker.mustcall.qual.NotOwning;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.util.concurrent.ChannelPromise;
import org.traffichunter.titan.core.util.concurrent.ScheduledPromise;
import org.traffichunter.titan.core.util.buffer.Buffer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * {@link SocketChannel}-backed {@link NetChannel} implementation.
 *
 * <p>The channel is always configured as non-blocking by {@link AbstractChannel}. Connect
 * completion, reads, and write-readiness registration are coordinated through the owning
 * {@link IOEventLoop}, while {@link ChannelWriteBuffer} keeps partially written buffers until
 * the socket becomes writable again.</p>
 *
 * @author yun, gkdbssla97
 */
public class NewIONetChannel extends AbstractChannel implements NetChannel {

    private static final Logger log = LoggerFactory.getLogger(NewIONetChannel.class);

    private final ChannelWriteBuffer channelWriteBuffer;
    private final Internal internal = new NewIOInternal();

    private @Nullable volatile ChannelPromise connectPromise;

    NewIONetChannel(ChannelHandShakeEventListener initializer) throws IOException {
        this(SocketChannel.open(), initializer);
    }

    NewIONetChannel(SocketChannel channel, ChannelHandShakeEventListener initializer) {
        super(channel, initializer);
        this.channelWriteBuffer = new ChannelWriteBuffer(AggregateChannelWriteBufferMetrics.processWide());
    }

    @Override
    public Internal internal() {
        return internal;
    }

    @Override
    public ChannelPromise connect(String host, int port, long timeOut, TimeUnit timeUnit) {
        return connect(new InetSocketAddress(host, port), timeOut, timeUnit);
    }

    @Override
    public ChannelPromise connect(InetSocketAddress remote, long timeOut, TimeUnit timeUnit) {
        ChannelPromise result = ChannelPromise.newPromise(this);
        Runnable connectTask = () -> {
            try {
                connectTransport(remote, timeOut, timeUnit);

                ChannelPromise pending = connectPromise;
                if (pending == null) {
                    if (isConnected()) {
                        result.success();
                    } else {
                        result.fail(new ChannelException("Connect completed without an active channel"));
                    }
                    return;
                }

                pending.addListener(connection -> {
                    if (connection.isSuccess()) {
                        result.success();
                        return;
                    }

                    Throwable error = connection.error();
                    result.fail(error != null
                            ? error
                            : new ChannelException("Failed to connect to " + remote));
                });
            } catch (Throwable error) {
                result.fail(new ChannelException("Failed to connect to " + remote, error));
            }
        };

        if (eventLoop().inEventLoop()) {
            connectTask.run();
        } else {
            try {
                eventLoop().execute(connectTask);
            } catch (Throwable error) {
                result.fail(new ChannelException("Failed to schedule connection to " + remote, error));
            }
        }
        return result;
    }

    @Override
    public ChannelPromise disconnect() {
        return ChannelIO.disconnect(this);
    }

    @Override
    public ChannelPromise write(@Owning Buffer buffer) {
        return ChannelIO.write(this, buffer);
    }

    @Override
    public ChannelPromise writeAndFlush(@Owning Buffer buffer) {
        return ChannelIO.writeAndFlush(this, buffer);
    }

    // setOption returns the same socket channel, which close() closes.
    @Override
    @SuppressWarnings("resourceleak")
    public <T> NetChannel setOption(SocketOption<T> option, T value) {
        try {
            channel().setOption(option, value);
        } catch (IOException e) {
            throw new ChannelException("Failed to set socket option = " + option.name() + " value = " + value, e);
        }
        return this;
    }

    @Override
    public @Nullable <T> T getOption(SocketOption<T> option) {
        try {
            return channel().getOption(option);
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public @Nullable SocketAddress localAddress() {
        try {
            return channel().getLocalAddress();
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public @Nullable SocketAddress remoteAddress() {
        try {
            return channel().getRemoteAddress();
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public boolean isConnected() {
        return channel().isConnected();
    }

    @Override
    public boolean isWritable() {
        return channelWriteBuffer.isWritable();
    }

    @Override
    public void close() {
        if (isRegistered()) {
            IOEventLoop owner = eventLoop();
            if (!owner.inEventLoop()) {
                try {
                    owner.execute(this::close);
                    return;
                } catch (RejectedExecutionException ignored) {
                    // The event loop can no longer mutate this channel, so direct cleanup is safe.
                }
            }
        }

        channelWriteBuffer.close();
        super.close();
    }

    private @NotOwning SocketChannel channel() {
        return (SocketChannel) super.selectableChannel();
    }

    void completeConnect() {
        if (!eventLoop().inEventLoop()) {
            eventLoop().execute(this::completeConnect);
            return;
        }

        ChannelPromise p = this.connectPromise;
        if (p != null && !p.isDone()) {
            p.success();
            connectPromise = null;
        }
    }

    void failConnect(Throwable error) {
        if (!eventLoop().inEventLoop()) {
            eventLoop().execute(() -> failConnect(error));
            return;
        }

        ChannelPromise p = this.connectPromise;
        if (p != null && !p.isDone()) {
            p.fail(error);
            connectPromise = null;
        }
    }

    private void connectTransport(InetSocketAddress remote, long timeOut, TimeUnit timeUnit) {
        if (isClosed()) {
            throw new ChannelException("Channel is closed");
        }

        ChannelPromise promise = eventLoop().newPromise(this);
        connectPromise = promise;

        try {
            if (connect0(remote)) {
                chain().processChannelConnecting(this);
                chain().processChannelAfterConnected(this);
                eventLoop().ioSelector().registerRead(this);
                accept(this);
                completeConnect();
                return;
            }
        } catch (IOException e) {
            throw new ChannelException("Failed to connect to " + remote, e);
        }

        if (timeOut > 0) {
            ScheduledPromise<?> timeoutPromise = eventLoop().schedule(
                () -> {
                    if (promise.isDone()) {
                        return;
                    }
                    promise.fail(new ChannelException("Connect timeout"));
                    close();
                }, timeOut, timeUnit);

            promise.addListener(f -> timeoutPromise.cancel());
        }
    }

    // connect() is declared to create a new close obligation, but the socket channel is the
    // same one close() already closes.
    @SuppressWarnings("resourceleak")
    private boolean connect0(InetSocketAddress remote) throws IOException {
        boolean connected = false;
        try {
            boolean connect = channel().connect(remote);
            if (!connect) {
                IOEventLoop eventLoop = eventLoop();
                eventLoop.execute(() -> {
                    try {
                        eventLoop.ioSelector().registerConnect(this);
                    } catch (IOException e) {
                        throw new ChannelException("Failed to register connect event", e);
                    }
                });
            }
            connected = true;
            return connect;
        } finally {
            if (!connected) {
                close();
            }
        }
    }

    private final class NewIOInternal implements Internal {

        @Override
        public int read(Buffer buffer) {
            if (isClosed()) {
                throw new ChannelException("Channel is closed");
            }

            ByteBuf byteBuf = buffer.byteBuf();
            ByteBuffer dst = byteBuf.nioBuffer(byteBuf.writerIndex(), byteBuf.writableBytes());

            try {
                int read = channel().read(dst);

                if (read > 0) {
                    byteBuf.writerIndex(byteBuf.writerIndex() + read);
                } else if (read < 0) {
                    close();
                }

                return read;
            } catch (IOException e) {
                log.warn("Failed to read from socket. channelId={}, remoteAddress={}", id(), remoteAddress(), e);
                close();
                return -1;
            }
        }

        // List.of hands the buffer to write(List), which the checker cannot follow.
        @Override
        @SuppressWarnings("resourceleak")
        public void write(@Owning Buffer buffer, ChannelPromise promise) {
            write(List.of(buffer), promise);
        }

        @Override
        public void write(List<Buffer> buffers, ChannelPromise promise) {
            if (isClosed()) {
                buffers.forEach(Buffer::release);
                promise.fail(new ChannelWriteException(
                        ChannelWriteException.Reason.NOT_SENT, "Already channel is closed"));
                return;
            }

            boolean wasWritable = channelWriteBuffer.isWritable();
            channelWriteBuffer.append(buffers, promise);
            if (wasWritable != channelWriteBuffer.isWritable()) {
                onWritabilityChanged(channelWriteBuffer.isWritable());
            }
        }

        @Override
        public void writeAndFlush(@Owning Buffer buffer, ChannelPromise promise) {
            try {
                write(buffer, promise);
                flush();
            } catch (RuntimeException e) {
                close();
                throw e;
            }
        }

        @Override
        public void flush() {
            if (isClosed()) {
                throw new ChannelException("Already channel is closed");
            }

            boolean wasWritable = channelWriteBuffer.isWritable();
            while (true) {
                Buffer buffer = channelWriteBuffer.current();
                if (buffer == null) {
                    break;
                }

                ByteBuf byteBuf = buffer.byteBuf();
                ByteBuffer nioBuffer = byteBuf.nioBuffer(byteBuf.readerIndex(), byteBuf.readableBytes());

                int written = write0(nioBuffer);
                if (written < 0) {
                    throw new ChannelException("Failed to write to socket");
                }
                // socket buffer full
                if (written == 0) {
                    setSignalWritability(true);
                    break;
                }

                channelWriteBuffer.consume(written);
            }

            if (channelWriteBuffer.isEmpty()) {
                setSignalWritability(false);
            }
            if (wasWritable != channelWriteBuffer.isWritable()) {
                onWritabilityChanged(channelWriteBuffer.isWritable());
            }
        }

        @Override
        public void onWritabilityChanged(boolean writable) {
            if (isClosed()) {
                return;
            }
            IOEventLoop owner = eventLoop();
            if (owner.isShuttingDown()) {
                return;
            }
            try {
                // Always defer so handlers cannot re-enter the write/flush that raised the event.
                owner.execute(() -> {
                    if (!isClosed() && !owner.isShuttingDown()) {
                        chain().processChannelWritabilityChanged(NewIONetChannel.this, writable);
                    }
                });
            } catch (RejectedExecutionException e) {
                if (!isClosed() && !owner.isShuttingDown()) {
                    throw e;
                }
            }
        }

        @Override
        public boolean finishConnect() throws IOException {
            if (!eventLoop().inEventLoop()) {
                throw new ChannelException("Should be called in event loop");
            }

            try {
                return channel().finishConnect();
            } catch (IOException e) {
                log.warn("Failed to finish connect = {}", e.getMessage());
                failConnect(e);
                close();
                throw e;
            }
        }

        private long write0(ByteBuffer[] byteBuffers, int offset, int length) {
            try {
                return channel().write(byteBuffers, offset, length);
            } catch (IOException e) {
                log.warn("Failed to write to socket. channelId={}, remoteAddress={}", id(), remoteAddress(), e);
                return -1;
            }
        }

        private long write0(ByteBuffer[] byteBuffers) {
            try {
                return channel().write(byteBuffers);
            } catch (IOException e) {
                log.warn("Failed to write to socket. channelId={}, remoteAddress={}", id(), remoteAddress(), e);
                return -1;
            }
        }

        private int write0(ByteBuffer byteBuffer) {
            try {
                return channel().write(byteBuffer);
            } catch (IOException e) {
                log.warn("Failed to write to socket. channelId={}, remoteAddress={}", id(), remoteAddress(), e);
                return -1;
            }
        }

        private void setSignalWritability(boolean enabled) {
            IOSelector ioSelector = eventLoop().ioSelector();
            try {
                if (enabled) {
                    ioSelector.registerWrite(NewIONetChannel.this);
                } else {
                    ioSelector.unregisterWrite(NewIONetChannel.this);
                }
            } catch (IOException e) {
                throw new ChannelException("Failed to register write event", e);
            }
        }
    }
}
