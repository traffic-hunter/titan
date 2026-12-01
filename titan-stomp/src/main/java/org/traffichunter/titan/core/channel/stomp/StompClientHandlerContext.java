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

import java.nio.charset.StandardCharsets;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.codec.stomp.StompException;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.message.DispatchRejectException;
import org.traffichunter.titan.core.message.DispatchResult;

/**
 * Handles protocol responses before application callbacks receive them.
 *
 * @author yun
 */
public final class StompClientHandlerContext {

    /**
     * Fails the request identified by an ERROR frame's receipt ID.
     *
     * <p>Queue refusal codes at the start of the {@code message} header become {@link DispatchRejectException}.
     * Any other or missing code is a general STOMP failure. An ERROR
     * without a receipt ID is still delivered to callbacks but cannot identify a pending request.</p>
     */
    public void failReceipt(StompFrame frame, StompClientChannel connection) {
        String receiptId = frame.getHeader(Elements.RECEIPT_ID);
        if (receiptId == null || receiptId.isBlank()) {
            return;
        }

        String message = frame.getHeader(Elements.MESSAGE);
        DispatchResult result = DispatchResult.fromCode(StompErrorCode.parse(message));

        String description = new String(frame.body(), StandardCharsets.UTF_8);
        if (description.isBlank()) {
            description = message == null || message.isBlank() ? "Received ERROR frame from server" : message;
        }
        RuntimeException error = result != null && result != DispatchResult.ACCEPTED
                ? new DispatchRejectException(result, description) : new StompException(description);
        connection.failReceipt(receiptId, error);
    }
}
