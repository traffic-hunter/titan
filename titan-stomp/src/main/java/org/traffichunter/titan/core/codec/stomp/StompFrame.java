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
package org.traffichunter.titan.core.codec.stomp;

import static org.traffichunter.titan.core.codec.stomp.StompHeaders.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.slf4j.helpers.MessageFormatter;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.util.MediaType;
import org.traffichunter.titan.core.util.Pair;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.core.util.Frame;

/**
 * STOMP command, headers, and body for Titan's native transport.
 *
 * <p>The byte-array factory keeps the array it is given, so the caller must not modify it
 * afterwards. The {@code Buffer} factory reads and releases its input. {@link #body()} returns a
 * copy, and {@link #toBuffer()} writes the frame to a buffer.</p>
 *
 * @author yungwang-o
 */
public final class StompFrame implements Frame<Elements, String>, StompFrames {

    private static final Logger log = LoggerFactory.getLogger(StompFrame.class);

    public static final StompFrame ERR_STOMP_FRAME =
            new StompFrame(new StompHeaders(StompVersion.STOMP_1_2), StompCommand.ERROR);

    public static final StompFrame PING =
            new StompFrame(
                    new StompHeaders(StompVersion.STOMP_1_2),
                    StompCommand.PING,
                    StompDelimiter.LF.getString().getBytes(StandardCharsets.UTF_8)
            );

    private static final byte[] CRLF = {StompDelimiter.CR.getHex(), StompDelimiter.LF.getHex()};

    private static final int HEADER_CAPACITY_HINT = 256;

    private final StompHeaders headers;

    private final StompCommand command;

    private final byte[] body;

    private StompFrame(final StompHeaders headers, final StompCommand command) {
        this(headers, command, new byte[] {});
    }

    private StompFrame(final StompHeaders headers, final StompCommand command, final byte [] body) {
        this.headers = headers;
        this.command = command;
        this.body = body;
    }

    public static StompFrame create(final StompHeaders headers, final StompCommand command) {
        return new StompFrame(headers, command);
    }

    /**
     * Creates a frame by copying the body and consuming the supplied buffer reference.
     */
    public static StompFrame create(final StompHeaders headers,
                                    final StompCommand command,
                                    final Buffer body) {

        try {
            return new StompFrame(headers, command, body.getBytes());
        } finally {
            body.release();
        }
    }

    public StompHeaders getHeaders() {
        return headers;
    }

    public StompCommand getCommand() {
        return command;
    }

    public static StompFrame create(final StompHeaders headers,
                                    final StompCommand command,
                                    final byte[] body) {

        return new StompFrame(headers, command, body);
    }

    @Override
    public StompCommand command() {
        return command;
    }

    @Override
    public Map<Elements, String> headers() {
        return headers.toMap();
    }

    @Override
    public byte[] body() {
        return body.clone();
    }

    /**
     * Returns an independently owned copy of the frame body.
     *
     * <p>The caller must release the returned buffer. New transport-neutral code should prefer
     * {@link #body()} when a byte array is sufficient.</p>
     */
    public Buffer getBody() {
        return Buffer.heap().alloc(body);
    }

    @Override
    public void addHeader(final Elements key, final String value) {
        headers.put(key, value);
    }

    @Override
    public @Nullable String getHeader(final Elements key) {
        return headers.get(key);
    }

    @Override
    public Buffer toBuffer() {
        if (command == StompCommand.PING) {
            return Buffer.heap().alloc(StompDelimiter.LF.getString());
        }

        // Sized for the body plus typical headers so the buffer does not grow while it is written.
        Buffer buffer = Buffer.heap().alloc(body.length + HEADER_CAPACITY_HINT);
        buffer.accumulateString(command.name()).accumulateBytes(CRLF);

        // Header names are fixed and hold nothing to escape.
        for (Entry<Elements, String> entry : headers.entrySet()) {
            buffer.accumulateString(entry.getKey().getName())
                    .accumulateByte(StompDelimiter.COLON.getHex())
                    .accumulateString(encode(entry.getValue(), command))
                    .accumulateBytes(CRLF);
        }
        buffer.accumulateBytes(CRLF);

        buffer.accumulateBytes(body);
        buffer.accumulateByte(StompDelimiter.NUL.getHex());

        return buffer;
    }

    public String toStringForLogging() {
        return toString(true);
    }

    @Override
    public String toString() {
        return toString(false);
    }

    public String toString(final boolean isLogging) {
        final StringBuilder sb = new StringBuilder();
        sb.append(command.name());

        // CRLF
        sb.append(StompDelimiter.CR.getCharacter()).append(StompDelimiter.LF.getCharacter());

        Set<Entry<Elements, String>> entries = headers.entrySet();
        for (Entry<Elements, String> entry : entries) {
            sb.append(entry.getKey().getName().toLowerCase());
            sb.append(StompDelimiter.COLON.getCharacter());

            if (entry.getKey() == Elements.PASSCODE) {
                sb.append("*****");
            } else {
                sb.append(entry.getValue());
            }
            sb.append(StompDelimiter.CR.getCharacter()).append(StompDelimiter.LF.getCharacter());
        }
        sb.append(StompDelimiter.CR.getCharacter()).append(StompDelimiter.LF.getCharacter());

        logging(isLogging, sb);

        sb.append(StompDelimiter.NUL.getCharacter());
        return sb.toString();
    }

    public record HeartBeat(long x, long y) {

        public static final HeartBeat DEFAULT = new HeartBeat(1_000, 1_000);

        public static final HeartBeat ZERO = new HeartBeat(0, 0);

        public static HeartBeat create(final long x, final long y) {
            return new HeartBeat(x, y);
        }

        public static HeartBeat create(final Pair<Long, Long> heartbeat) {
            return new HeartBeat(heartbeat.first(), heartbeat.second());
        }

        /**
         * Header is null (x: 0, y: 0)
         */
        public static HeartBeat doParse(@Nullable final String header) {
            if (header == null) {
                return new HeartBeat(0, 0);
            }

            final String[] token = header.split(StompDelimiter.COMMA.getString());
            if (token.length != 2) {
                throw new StompFrameException("Invalid heartbeat: " + header);
            }

            return new HeartBeat(Long.parseLong(token[0].trim()), Long.parseLong(token[1].trim()));
        }

        public String value() {
            return x + "," + y;
        }

        @Override
        public String toString() {
            return "x=" + x + ", y=" + y;
        }

        public static long computePingClientToServer(final HeartBeat client, final HeartBeat server) {
            if (client.x == 0 || server.y == 0) {
                return 0;
            }

            return Math.max(client.x, server.y);
        }

        public static long computePongServerToClient(final HeartBeat client, final HeartBeat server) {
            if (client.y == 0 || server.x == 0) {
                return 0;
            }

            return Math.max(client.y, server.x);
        }
    }

    public static StompFrame errorFrame(final String message, final String body) {
        return errorFrame(StompHeaders.create(), message, body);
    }

    public static StompFrame errorFrame(final StompHeaders headers, final String message, final String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        StompFrame errorFrame = new StompFrame(headers, StompCommand.ERROR, bytes);
        errorFrame.addHeader(Elements.MESSAGE, message);
        errorFrame.addHeader(Elements.CONTENT_LENGTH, String.valueOf(bytes.length));
        errorFrame.addHeader(Elements.CONTENT_TYPE, MediaType.TEXT_PLAIN);

        return errorFrame;
    }

    public static Buffer errorFrame(final String message) {
        return Buffer.heap().alloc(message);
    }

    public static String formatString(final String message, final Object... obj) {
        return MessageFormatter.basicArrayFormat(message, obj);
    }

    /**
     * @deprecated Only the unused {@code StompFrameDispatchHandler} calls this, and it reads frames
     * differently from {@link StompChannelDecoder}, which parses every frame on a connection.
     */
    @Deprecated(since = "0.9.3", forRemoval = true)
    public static StompFrame doParse(final String stomp, final StompHeaders headers) {

        int lastIdx = stomp.lastIndexOf(StompDelimiter.NUL.getCharacter());
        if (lastIdx == -1) {
            return StompFrame.ERR_STOMP_FRAME;
        }

        String frameData = stomp.substring(0, lastIdx);

        String[] splitFrameData = frameData.split("\r\n");

        if (splitFrameData.length == 0) {
            return StompFrame.ERR_STOMP_FRAME;
        }

        StompCommand command = StompCommand.valueOf(splitFrameData[0].toUpperCase());

        for (int i = 1; i < splitFrameData.length; i++) {
            String splitFrameDatum = splitFrameData[i];

            if (splitFrameDatum.isEmpty()) {
                break;
            }

            int idx = splitFrameDatum.indexOf(":");
            if (idx < 0) {
                return StompFrame.ERR_STOMP_FRAME;
            }

            String key;
            String value;
            try {
                key = StompHeaders.decode(splitFrameDatum.substring(0, idx), command);
                value = StompHeaders.decode(splitFrameDatum.substring(idx + 1), command);
            } catch (StompFrameException error) {
                return StompFrame.ERR_STOMP_FRAME;
            }

            headers.put(Elements.convertToElements(key), value);
        }

        final byte[] body = splitFrameData[splitFrameData.length - 1].getBytes(StandardCharsets.UTF_8);
        return StompFrame.create(headers, command, body);
    }

    public interface AckMode {
        String AUTO = "auto";
        String CLIENT = "client";
        String CLIENT_INDIVIDUAL = "client-individual";
    }

    private void logging(boolean isLogging, StringBuilder sb) {
        String bodyText = new String(body, StandardCharsets.UTF_8);
        if (isLogging && bodyText.length() >= 100) {
            String pre = bodyText.substring(0, 30);
            String post = bodyText.substring(bodyText.length() - 30);
            sb.append(pre).append(".............").append(post);
        } else {
            sb.append(bodyText);
        }
    }

    public static class StompFrameException extends StompException {

        public StompFrameException() {
        }

        public StompFrameException(final String message) {
            super(message);
        }

        public StompFrameException(final String message, final Throwable cause) {
            super(message, cause);
        }

        public StompFrameException(final Throwable cause) {
            super(cause);
        }

        public StompFrameException(final String message, final Throwable cause, final boolean enableSuppression,
                                   final boolean writableStackTrace) {
            super(message, cause, enableSuppression, writableStackTrace);
        }
    }
}
