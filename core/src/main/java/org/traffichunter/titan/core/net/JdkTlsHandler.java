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
package org.traffichunter.titan.core.net;

import org.checkerframework.checker.mustcall.qual.Owning;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.channel.ChannelWriteException;
import org.traffichunter.titan.core.channel.ChannelOutBoundHandlerChain;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.util.concurrent.ChannelPromise;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.core.util.buffer.Buffers;

import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLException;
import java.util.List;
import java.util.ArrayList;
import java.nio.ByteBuffer;

/**
 * @author yun
 */
class JdkTlsHandler extends TlsHandler {

    private static final Logger log = LoggerFactory.getLogger(JdkTlsHandler.class);

    private final TlsTaskExecutor taskExecutor;
    private @Nullable ChannelPromise closeResult;
    private boolean delegatedTaskRunning;

    JdkTlsHandler(SSLEngine sslEngine) {
        this(sslEngine, TlsTaskExecutor.immediate());
    }

    JdkTlsHandler(SSLEngine sslEngine, TlsTaskExecutor taskExecutor) {
        super(sslEngine);
        this.taskExecutor = taskExecutor;
    }

    @Override
    void handleHandshake(NetChannel channel, ChannelPromise handshakeResult) {
        if (handshakeResult.isDone()) {
            return;
        }

        try {
            while (!handshakeResult.isDone()) {
                switch (sslEngine.getHandshakeStatus()) {
                    case NEED_TASK -> {
                        if (!executeDelegatedTasks(channel, handshakeResult)) {
                            return;
                        }
                    }
                    case NEED_UNWRAP -> {
                        return;
                    }
                    case NEED_UNWRAP_AGAIN -> unwrapAgain(channel);
                    case NEED_WRAP -> writeHandshake(channel);
                    case FINISHED, NOT_HANDSHAKING -> {
                        handshakeResult.success();
                        return;
                    }
                }
            }
        } catch (Throwable error) {
            handshakeResult.fail(new NetSecureException("Failed to handle TLS handshake", error));
            channel.close();
        }
    }

    // The records travel on as one request, which the checker cannot follow through a List.
    @Override
    @SuppressWarnings("resourceleak")
    public void sparkChannelWrite(
            NetChannel channel,
            @Owning Buffer plainText,
            ChannelPromise promise,
            ChannelOutBoundHandlerChain chain
    ) {
        // One plaintext may become several records, which travel on as a single request.
        List<Buffer> records = new ArrayList<>();
        try {
            if (!isCompletedHandshake() || sslEngine.isOutboundDone()) {
                throw new NetSecureException("TLS channel is not in a valid state for writing");
            }
            while (plainText.isReadable()) {
                records.add(wrap(plainText));
            }
        } catch (Throwable error) {
            records.forEach(Buffer::release);
            promise.fail(new ChannelWriteException(
                    ChannelWriteException.Reason.NOT_SENT, "TLS handler refused the write", error));
            chain.sparkExceptionCaught(error);
            channel.close();
            return;
        } finally {
            plainText.release();
        }

        try {
            chain.sparkChannelWrite(channel, records, promise);
        } catch (Throwable error) {
            chain.sparkExceptionCaught(error);
            channel.close();
        }
    }

    @Override
    public void sparkExceptionCaught(Throwable error, ChannelOutBoundHandlerChain chain) {
        log.error("Failed to write data to TLS channel", error);
        chain.sparkExceptionCaught(error);
    }

    @Override
    protected @Nullable Buffer decode(NetChannel channel, Buffer encrypted) {
        if (delegatedTaskRunning) {
            return null;
        }

        Buffer plainText = null;
        try {
            plainText = unwrap(channel, encrypted);
            ChannelPromise result = handshakeResult;
            if (result != null && !result.isDone()) {
                handleHandshake(channel, result);
            }

            if (plainText != null && !plainText.isReadable()) {
                plainText.release();
                return null;
            }
            return plainText;
        } catch (Throwable error) {
            if (plainText != null) {
                plainText.release();
            }
            ChannelPromise result = handshakeResult;
            if (result != null && !result.isDone()) {
                result.fail(error);
            }
            channel.close();
            return null;
        }
    }

    private boolean executeDelegatedTasks(NetChannel channel, ChannelPromise result) {
        if (delegatedTaskRunning) {
            return false;
        }

        if (taskExecutor == TlsTaskExecutor.immediate()) {
            runDelegatedTasks();
            return true;
        }

        delegatedTaskRunning = true;
        taskExecutor.execute(() -> {
            try {
                runDelegatedTasks();
                resumeHandshake(channel, result, null);
            } catch (Throwable error) {
                resumeHandshake(channel, result, error);
            }
        });
        return false;
    }

    private void runDelegatedTasks() {
        Runnable task;
        while ((task = sslEngine.getDelegatedTask()) != null) {
            task.run();
        }
    }

    private void resumeHandshake(
            NetChannel channel,
            ChannelPromise result,
            @Nullable Throwable taskFailure
    ) {
        channel.eventLoop().execute(() -> {
            delegatedTaskRunning = false;

            if (taskFailure != null) {
                result.fail(new NetSecureException("Failed to execute delegated TLS task", taskFailure));
                channel.close();
                return;
            }
            if (result.isDone() || channel.isClosed()) {
                return;
            }

            handleHandshake(channel, result);
            if (!result.isFailed() && !channel.isClosed()) {
                resumeDecode(channel);
            }
        });
    }

    @Override
    public ChannelPromise close(NetChannel channel) {
        if (closeResult != null) {
            return closeResult;
        }

        ChannelPromise channelPromise = ChannelPromise.newPromise(channel);
        closeResult = channelPromise;

        Promise<Void> result = channel.eventLoop().submit(() -> {
            if (!sslEngine.isOutboundDone()) {
                sslEngine.closeOutbound();
            }

            Buffer closeNotify;
            try {
                closeNotify = wrapCloseNotify();
            } catch (SSLException e) {
                throw new NetSecureException("Failed to create TLS close_notify", e);
            }

            if (!closeNotify.isReadable()) {
                closeNotify.release();
                return;
            }

            write(channel, closeNotify);
        });
        result.onSuccess(ignored -> channelPromise.success());
        result.onFailure(error -> {
            channelPromise.fail(error);
            channel.close();
        });

        return channelPromise;
    }

    private Buffer wrap(Buffer plainBuffer) throws SSLException {
        int packetSize = sslEngine.getSession().getPacketBufferSize();
        Buffer encrypted = Buffer.direct().alloc(packetSize);
        try {
            while (true) {
                ByteBuffer src = Buffers.readableByteBuffer(plainBuffer);
                ByteBuffer dest = Buffers.writableByteBuffer(encrypted);

                SSLEngineResult sslResult = sslEngine.wrap(src, dest);

                plainBuffer.skipBytes(sslResult.bytesConsumed());
                Buffers.updateWriterIndex(encrypted, sslResult.bytesProduced());

                switch (sslResult.getStatus()) {
                    case OK -> {
                        if (sslResult.bytesProduced() == 0 && sslResult.bytesConsumed() == 0) {
                            throw new NetSecureException("TLS wrap made no progress: " + sslResult.getHandshakeStatus());
                        }

                        return encrypted;
                    }
                    case BUFFER_OVERFLOW -> {
                        int newSize = sslEngine.getSession().getPacketBufferSize();
                        encrypted.expand(newSize);
                    }
                    case BUFFER_UNDERFLOW ->
                            throw new NetSecureException("Unexpected underflow while wrapping TLS data");
                    case CLOSED -> throw new NetSecureException("TLS outbound is closed");
                    default -> throw new NetSecureException("Unknown TLS status: " + sslResult.getStatus());
                }
            }
        } catch (Throwable error) {
            encrypted.release();
            throw error;
        }
    }

    private @Nullable Buffer unwrap(NetChannel channel, Buffer encrypted) throws SSLException {
        int appBufferSize = sslEngine.getSession().getApplicationBufferSize();
        Buffer plainText = Buffer.direct().alloc(appBufferSize);
        try {
            while (true) {
                ByteBuffer src = Buffers.readableByteBuffer(encrypted);
                ByteBuffer dest = Buffers.writableByteBuffer(plainText);

                SSLEngineResult sslResult = sslEngine.unwrap(src, dest);

                encrypted.skipBytes(sslResult.bytesConsumed());
                Buffers.updateWriterIndex(plainText, sslResult.bytesProduced());

                switch (sslResult.getStatus()) {
                    case OK -> {
                        return plainText;
                    }
                    case BUFFER_OVERFLOW -> {
                        int newSize = sslEngine.getSession().getApplicationBufferSize();
                        plainText.expand(newSize);
                    }
                    case BUFFER_UNDERFLOW -> {
                        plainText.release();
                        return null;
                    }
                    case CLOSED -> {
                        close(channel);
                        return plainText;
                    }
                    default -> throw new NetSecureException("Unknown TLS status: " + sslResult.getStatus());
                }
            }
        } catch (Throwable error) {
            plainText.release();
            throw error;
        }
    }

    private void writeHandshake(NetChannel channel) throws SSLException {
        Buffer empty = Buffer.heap().empty();
        Buffer encrypted;
        try {
            encrypted = wrap(empty);
        } finally {
            empty.release();
        }
        if (!encrypted.isReadable()) {
            encrypted.release();
            return;
        }

        // The handshake packet is already encrypted and must bypass this outbound handler.
        write(channel, encrypted);
    }

    private void unwrapAgain(NetChannel channel) throws SSLException {
        Buffer empty = Buffer.heap().empty();
        Buffer plainText;
        try {
            plainText = unwrap(channel, empty);
        } finally {
            empty.release();
        }
        if (plainText == null) {
            return;
        }

        boolean unexpected = plainText.isReadable();
        plainText.release();
        if (unexpected) {
            throw new NetSecureException("Unexpected application data while advancing TLS handshake");
        }
    }

    private void write(NetChannel channel, @Owning Buffer buffer) {
        ChannelPromise admitted = ChannelPromise.newPromise(channel);
        channel.internal().write(buffer, admitted);
        if (admitted.isFailed()) {
            throw new NetSecureException("Failed to write TLS record", admitted.error());
        }
        channel.internal().flush();
    }

    private Buffer wrapCloseNotify() throws SSLException {
        Buffer source = Buffer.heap().empty();
        try {
            return wrapCloseNotify(source);
        } finally {
            source.release();
        }
    }

    private Buffer wrapCloseNotify(Buffer source) throws SSLException {
        Buffer encrypted = Buffer.direct().alloc(sslEngine.getSession().getPacketBufferSize());
        try {
            while (!sslEngine.isOutboundDone()) {
                SSLEngineResult sslResult = sslEngine.wrap(
                        Buffers.readableByteBuffer(source),
                        Buffers.writableByteBuffer(encrypted)
                );

                Buffers.updateWriterIndex(encrypted, sslResult.bytesProduced());

                switch (sslResult.getStatus()) {
                    case OK, CLOSED -> {
                        // Continue until outbound is completely closed.
                    }
                    case BUFFER_OVERFLOW ->
                            encrypted.expand(sslEngine.getSession().getPacketBufferSize());
                    case BUFFER_UNDERFLOW ->
                            throw new NetSecureException("Unexpected underflow while creating TLS close_notify");
                }

                if (sslResult.bytesConsumed() == 0 && sslResult.bytesProduced() == 0 && !sslEngine.isOutboundDone()) {
                    throw new NetSecureException("TLS close_notify wrap made no progress");
                }
            }

            return encrypted;
        } catch (Throwable error) {
            encrypted.release();
            throw error;
        }
    }
}
