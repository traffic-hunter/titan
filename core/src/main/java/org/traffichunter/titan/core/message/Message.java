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
package org.traffichunter.titan.core.message;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.IdGenerator;

/**
 * Message stored and routed by Titan's dispatcher queues.
 *
 * <p>The payload is kept as a heap byte array rather than a reference-counted transport buffer.
 * The constructor copies the supplied array, so queued messages do not retain codec or network
 * resources and do not require explicit release.</p>
 *
 * <p>Every message belongs to a destination group. Messages built without one belong to
 * {@link DestinationGroups#DEFAULT}.</p>
 *
 * <p>The content type is the MIME type the producer gave the body, or {@code null} when it gave
 * none. Titan does not read it; exporters hand it on to subscribers.</p>
 *
 * @author yungwang-o
 */
public final class Message {

    private final String uniqueId = IdGenerator.uuid();

    private final String group;

    private final Destination destination;

    private final Instant createdAt;

    private @Nullable Instant dispatchedAt;

    private final String producerId;

    private final long size;

    private final byte[] body;

    private final @Nullable String contentType;

    /** Message in the default group. */
    public Message(final Destination destination,
                   final Instant createdAt,
                   final String producerId,
                   final byte[] body
    ) {
        this(DestinationGroups.DEFAULT, destination, createdAt, producerId, body);
    }

    public Message(final String group,
                   final Destination destination,
                   final Instant createdAt,
                   final String producerId,
                   final byte[] body
    ) {
        this(group, destination, createdAt, producerId, body, null);
    }

    public Message(final String group,
                   final Destination destination,
                   final Instant createdAt,
                   final String producerId,
                   final byte[] body,
                   final @Nullable String contentType
    ) {
        this.group = Objects.requireNonNull(group, "group");
        this.destination = Objects.requireNonNull(destination, "routingKey");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.producerId = Objects.requireNonNull(producerId, "producerId");
        this.body = Objects.requireNonNull(body, "body").clone();
        this.size = this.body.length;
        this.contentType = contentType;
    }

    // Shares the body, which the constructor above would copy.
    private Message(final Message source, final Destination destination) {
        this.group = source.group;
        this.destination = Objects.requireNonNull(destination, "routingKey");
        this.createdAt = source.createdAt;
        this.producerId = source.producerId;
        this.body = source.body;
        this.size = source.size;
        this.contentType = source.contentType;
    }

    public static MessageBuilder builder() {
        return new MessageBuilder();
    }

    /** A new message with the same content for another destination. Both share one body array. */
    public Message withDestination(final Destination destination) {
        return new Message(this, destination);
    }

    public String getUniqueId() {
        return uniqueId;
    }

    public String getGroup() {
        return group;
    }

    public Destination getDestination() {
        return destination;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public @Nullable Instant getDispatchedAt() {
        return dispatchedAt;
    }

    public String getProducerId() {
        return producerId;
    }

    public long getSize() {
        return size;
    }

    public byte[] getBody() {
        return body;
    }

    public @Nullable String getContentType() {
        return contentType;
    }

    public void setDispatchAt(final Instant dispatchedAt) {
        this.dispatchedAt = dispatchedAt;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Message message)) {
            return false;
        }
        return getSize() == message.getSize() && Objects.equals(
                getUniqueId(), message.getUniqueId()) && Objects.equals(
                getGroup(), message.getGroup()) && Objects.equals(
                getDestination(), message.getDestination()) && Objects.equals(getCreatedAt(),
                message.getCreatedAt()) && Objects.equals(getDispatchedAt(), message.getDispatchedAt())
                && Objects.equals(getProducerId(), message.getProducerId())
                && Objects.equals(getContentType(), message.getContentType()) && Objects.deepEquals(
                getBody(), message.getBody());
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                getUniqueId(),
                getGroup(),
                getDestination(),
                getCreatedAt(),
                getDispatchedAt(),
                getProducerId(), getContentType(), getSize(), Arrays.hashCode(getBody())
        );
    }

    @Override
    public String toString() {
        return "{" +
                "uniqueId:'" + uniqueId + '\'' +
                ", group:'" + group + '\'' +
                ", routingKey:" + destination +
                ", createdAt:" + createdAt +
                ", dispatchedAt:" + dispatchedAt +
                ", producerId:'" + producerId + '\'' +
                ", contentType:" + contentType +
                ", size:" + size +
                ", body:" + Arrays.toString(body) +
                '}';
    }

    public static final class MessageBuilder {

        private @Nullable String group;
        private @Nullable Destination destination;
        private @Nullable Instant createdAt;
        private @Nullable String producerId;
        private byte @Nullable [] body;
        private @Nullable String contentType;

        private MessageBuilder() {
        }

        /** Null or blank means the default group. */
        public MessageBuilder group(@Nullable String group) {
            this.group = group;
            return this;
        }

        public MessageBuilder destination(Destination destination) {
            this.destination = destination;
            return this;
        }

        public MessageBuilder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public MessageBuilder producerId(String producerId) {
            this.producerId = producerId;
            return this;
        }

        public MessageBuilder body(byte[] body) {
            this.body = body;
            return this;
        }

        public MessageBuilder contentType(@Nullable String contentType) {
            this.contentType = contentType;
            return this;
        }

        public Message build() {
            return new Message(
                    DestinationGroups.normalize(group),
                    Objects.requireNonNull(destination, "routingKey"),
                    Objects.requireNonNull(createdAt, "createdAt"),
                    Objects.requireNonNull(producerId, "producerId"),
                    Objects.requireNonNull(body, "body"),
                    contentType);
        }
    }
}
