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

import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.message.DispatchResult;

/**
 * Codes the server puts at the start of the {@code message} header of every ERROR frame.
 *
 * <p>STOMP has no status codes, so the code rides in the standard {@code message} header,
 * followed by a space and the fixed text of the code, e.g. {@code 3001 Too many subscriptions}.
 * The body says what went wrong in that case. Codes from 1000 to 1003 are destination queue
 * refusals and match {@link DispatchResult#code()}.</p>
 *
 * @author yun
 */
public enum StompErrorCode {

    QUEUE_FULL(DispatchResult.FULL.code(), "Queue full"),
    QUEUE_PAUSED(DispatchResult.PAUSED.code(), "Queue paused"),
    MESSAGE_TOO_LARGE(DispatchResult.TOO_LARGE.code(), "Message too large"),
    QUEUE_CLOSED(DispatchResult.CLOSED.code(), "Queue closed"),

    NOT_CONNECTED(2000, "Not connected"),
    ALREADY_CONNECTED(2001, "Already connected"),
    UNSUPPORTED_VERSION(2002, "Unsupported version"),
    CONNECT_TIMEOUT(2003, "CONNECT timeout"),
    AUTHENTICATION_FAILED(2004, "Authentication failed"),

    FRAME_TOO_LARGE(2100, "Frame too large"),
    INVALID_FRAME(2101, "Invalid frame"),

    INVALID_SUBSCRIBE(3000, "Invalid SUBSCRIBE"),
    TOO_MANY_SUBSCRIPTIONS(3001, "Too many subscriptions"),
    DUPLICATE_SUBSCRIPTION(3002, "Duplicate subscription"),

    INVALID_UNSUBSCRIBE(3100, "Invalid UNSUBSCRIBE"),
    UNKNOWN_SUBSCRIPTION(3101, "Unknown subscription"),

    INVALID_SEND(3200, "Invalid SEND"),
    DISPATCH_FAILED(3201, "Dispatch failed"),
    NO_SUBSCRIPTIONS(3202, "No subscriptions"),

    INVALID_ACK(3300, "Invalid ACK"),
    INVALID_TRANSACTION(3301, "Invalid transaction"),
    UNKNOWN_TRANSACTION(3302, "Unknown transaction"),
    DUPLICATE_TRANSACTION(3303, "Duplicate transaction"),
    ;

    private final int code;
    private final String message;

    StompErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    /** Builds the ERROR frame for this code with {@code detail} as its body, or an empty body. */
    public StompFrame frame(@Nullable String detail) {
        return StompFrame.errorFrame(code + " " + message, detail == null ? "" : detail);
    }

    /**
     * Reads the code at the start of an ERROR {@code message} header.
     *
     * @return the code, or {@code -1} when the header does not start with one
     */
    public static int parse(@Nullable String message) {
        if (message == null) {
            return -1;
        }
        int end = message.indexOf(' ');
        try {
            return Integer.parseInt(end < 0 ? message : message.substring(0, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Returns the code with that number, or {@code null} when Titan has none. */
    public static @Nullable StompErrorCode fromCode(int code) {
        for (StompErrorCode value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static StompErrorCode of(DispatchResult refusal) {
        return switch (refusal) {
            case FULL -> QUEUE_FULL;
            case PAUSED -> QUEUE_PAUSED;
            case TOO_LARGE -> MESSAGE_TOO_LARGE;
            case CLOSED -> QUEUE_CLOSED;
            case ACCEPTED -> throw new IllegalArgumentException("ACCEPTED is not a refusal");
        };
    }
}
