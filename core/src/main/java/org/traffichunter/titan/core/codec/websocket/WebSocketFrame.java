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
package org.traffichunter.titan.core.codec.websocket;

import org.checkerframework.checker.mustcall.qual.NotOwning;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.traffichunter.titan.core.codec.frame.Frame;
import org.traffichunter.titan.core.util.Protocol;
import org.traffichunter.titan.core.util.buffer.Buffer;

import static org.traffichunter.titan.core.codec.websocket.WebSocketFrameHeader.*;

/**
 * @author yun
 */
public class WebSocketFrame implements Frame {

    private final WebSocketFrameHeader header;
    private final Buffer payload;
    private final Protocol subProtocol;

    public WebSocketFrame(WebSocketFrameHeader header, @Owning Buffer payload) {
        this(header, payload, Protocol.STOMP);
    }

    public WebSocketFrame(WebSocketFrameHeader header, @Owning Buffer payload, String subProtocol) {
        this(header, payload, Protocol.subProtocol(subProtocol));
    }

    // The frame owns its payload. Whoever consumes the frame releases it through payload().
    @SuppressWarnings("resourceleak")
    public WebSocketFrame(WebSocketFrameHeader header, @Owning Buffer payload, Protocol subProtocol) {
        this.header = header;
        this.payload = payload;
        this.subProtocol = subProtocol;
    }

    public WebSocketFrameHeader header() {
        return header;
    }

    public @NotOwning Buffer payload() {
        return payload;
    }

    public Protocol subProtocol() {
        return subProtocol;
    }

    /**
     * Encodes this frame into the RFC 6455 wire representation.
     *
     * <p>The returned buffer owns independent storage. This method does not consume or release
     * the frame payload.</p>
     */
    @Override
    public Buffer toBuffer() {
        long payloadLength = header.getPayloadLength();
        if (payloadLength != payload.length()) {
            throw new WebSocketFrameException("Frame payload length mismatch: header=" + payloadLength + ", actual=" + payload.length());
        }

        Buffer frame = Buffer.heap().alloc(Math.addExact(header.size(), payload.length()));
        try {
            int firstByte = (header.isFin() ? 0x80 : 0) | header.getOpCode().code();
            int maskBit = header.isMasked() ? 0x80 : 0;
            frame.accumulateByte((byte) firstByte);

            if (payloadLength <= 125) {
                frame.accumulateByte((byte) (maskBit | (int) payloadLength));
            } else if (payloadLength <= 0xFFFF) {
                frame.accumulateByte((byte) (maskBit | 126));
                frame.accumulateUnsignedShort((int) payloadLength);
            } else {
                frame.accumulateByte((byte) (maskBit | 127));
                frame.accumulateLong(payloadLength);
            }

            byte[] payloadBytes = payload.getBytes();
            if (header.isMasked()) {
                frame.accumulateInt(header.getMaskingKey());
                payloadBytes = WebSocketFrameHeader.unmask(payloadBytes, header.getMaskingKey());
            }
            frame.accumulateBytes(payloadBytes);
            return frame;
        } catch (Exception e) {
            frame.release();
            throw new WebSocketFrameException("WebSocket frame encoding failed: " + e.getMessage());
        }
    }

    public static boolean isControlFrame(OpCode opcode) {
        return opcode == OpCode.CLOSE || opcode == OpCode.PING || opcode == OpCode.PONG;
    }

    public static boolean isDataFrame(OpCode opcode) {
        return opcode == OpCode.TEXT || opcode == OpCode.BINARY;
    }

    public boolean isControlFrame() {
        return isControlFrame(header.getOpCode());
    }

    public boolean isDataFrame() {
        return isDataFrame(header.getOpCode());
    }

    @Override
    public String toString() {
        return "WebSocketFrame{opCode=" + header.getOpCode()
                + ", fin=" + header.isFin()
                + ", masked=" + header.isMasked()
                + ", payloadLength=" + header.getPayloadLength()
                + ", subProtocol=" + subProtocol + "}";
    }
}
