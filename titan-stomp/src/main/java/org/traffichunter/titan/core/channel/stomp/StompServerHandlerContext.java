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

import static org.traffichunter.titan.core.codec.stomp.StompFrame.create;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.codec.stomp.StompCommand;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompHeaders;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.util.secure.auth.authentication.Authentication;
import org.traffichunter.titan.core.util.secure.auth.authentication.AuthenticationImpl;

public final class StompServerHandlerContext {

    private static final Logger log = LoggerFactory.getLogger(StompServerHandlerContext.class);

    private final StompServerChannel serverConnection;
    private final StompServerOption option;
    private final Authentication authentication;
    private final StompProtocolMetrics metrics;

    public StompServerHandlerContext(StompServerChannel serverConnection) {
        this(serverConnection, new AuthenticationImpl());
    }

    public StompServerHandlerContext(
            StompServerChannel serverConnection,
            Authentication authentication
    ) {
        this(serverConnection, authentication, StompProtocolMetrics.processWide());
    }

    StompServerHandlerContext(
            StompServerChannel serverConnection,
            Authentication authentication,
            StompProtocolMetrics metrics
    ) {
        this.serverConnection = serverConnection;
        this.option = serverConnection.option();
        this.authentication = authentication;
        this.metrics = metrics;
    }

    public StompServerChannel serverConnection() {
        return serverConnection;
    }

    public StompServerOption option() {
        return option;
    }

    public Authentication authentication() {
        return authentication;
    }

    public void receipt(StompFrame frame, StompClientChannel connection) {
        String receipt = frame.getHeader(Elements.RECEIPT);
        if(receipt != null) {
            StompFrame receiptFrame = create(StompHeaders.create(), StompCommand.RECEIPT);
            receiptFrame.addHeader(Elements.RECEIPT_ID, receipt);

            connection.send(receiptFrame);
        }
    }

    public void sendErrorAndClose(StompFrame sf, StompFrame response, StompClientChannel connection) {
        String receiptId = sf.getHeader(Elements.RECEIPT);
        if (receiptId != null) {
            response.addHeader(Elements.RECEIPT_ID, receiptId);
        }
        response.addHeader(Elements.CONTENT_LENGTH, Integer.toString(response.body().length));
        metrics.errorSent(StompErrorCode.fromCode(StompErrorCode.parse(response.getHeader(Elements.MESSAGE))));
        connection.send(response)
                .onSuccess(sent -> connection.close())
                .onFailure(sendError -> {
                    log.warn("Failed to send STOMP ERROR. session={}", connection.session(), sendError);
                    connection.close();
                });
    }
}
