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
package org.traffichunter.titan.dispatch;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;

/**
 * Registry of destination queues.
 *
 * <p>A path finder does not deliver messages. It finds the queue for a destination, creating it
 * when needed, and queue consumers deliver from the {@link DispatcherQueue}.</p>
 *
 * <p>{@link DestinationGroupRegistry} is the default implementation. It keeps queues in
 * named {@link DestinationGroup}s. Each group is itself a {@code PathFinder} over the
 * queues it owns.</p>
 *
 * <p>Methods that take only a {@link Destination} address the default group. The
 * overloads that also take a group name reach other groups. A path finder that has no
 * notion of groups serves the default group and refuses every other name, so a message
 * aimed at an unknown group fails instead of landing in the wrong queue.</p>
 *
 * @author yungwang-o
 */
public interface PathFinder {

    /**
     * Returns Titan's default destination registry implementation.
     *
     * <p>The default is a {@link DestinationGroupRegistry}. Queues created through
     * {@link #getOrPut(Destination)} belong to its default group.</p>
     */
    static PathFinder getDefault() {
        return new DestinationGroupRegistry();
    }

    /** Returns the default destination registry with an automatic queue byte limit. */
    static PathFinder getDefault(long maxPendingBytes) {
        return new DestinationGroupRegistry(maxPendingBytes);
    }

    /** Returns the default destination registry with byte pause and resume thresholds. */
    static PathFinder getDefault(long maxPendingBytes, long resumePendingBytes) {
        return new DestinationGroupRegistry(maxPendingBytes, resumePendingBytes);
    }

    /**
     * Returns the queue for the destination, or {@code null} when it has not been created.
     */
    @Nullable DispatcherQueue get(Destination destination);

    /**
     * Returns the existing queue or creates one for this destination.
     */
    @CanIgnoreReturnValue
    DispatcherQueue getOrPut(Destination destination);

    /**
     * Returns the queue for the destination inside the named group, or {@code null} when
     * it has not been created. Looking up a group never creates it.
     *
     * @throws UnsupportedOperationException when this path finder cannot serve the group
     */
    default @Nullable DispatcherQueue get(String group, Destination destination) {
        if (DestinationGroups.isDefault(group)) {
            return get(destination);
        }
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + " has no destination group " + group);
    }

    /**
     * Returns the existing queue or creates one for this destination inside the named
     * group. Implementations that manage groups create the group on first use.
     *
     * @throws UnsupportedOperationException when this path finder cannot serve the group
     */
    @CanIgnoreReturnValue
    default DispatcherQueue getOrPut(String group, Destination destination) {
        if (DestinationGroups.isDefault(group)) {
            return getOrPut(destination);
        }
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + " has no destination group " + group);
    }

    /**
     * Returns the existing queue or creates one with the requested byte limit.
     *
     * <p>If the queue already exists, implementations should return it without
     * changing its byte limit.</p>
     */
    @CanIgnoreReturnValue
    DispatcherQueue getOrPut(Destination destination, long maxPendingBytes);

    /**
     * Returns the existing queue or creates one with the requested byte limit inside the
     * named group. An existing queue keeps the byte limit it was created with.
     *
     * @throws UnsupportedOperationException when this path finder cannot serve the group
     */
    @CanIgnoreReturnValue
    default DispatcherQueue getOrPut(String group, Destination destination, long maxPendingBytes) {
        if (DestinationGroups.isDefault(group)) {
            return getOrPut(destination, maxPendingBytes);
        }
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + " has no destination group " + group);
    }

    /**
     * Returns queues matching the destination pattern.
     *
     * <p>Exact destinations return at most one queue. A pattern returns every queue it matches:
     * {@code /orders/*} the queues one segment below {@code /orders}, and {@code /orders/**}
     * the {@code /orders} queue and everything below it.</p>
     */
    List<DispatcherQueue> searchAll(Destination destination);

    /**
     * Returns queues of the named group matching the destination pattern. Looking up a group
     * never creates it.
     *
     * @throws UnsupportedOperationException when this path finder cannot serve the group
     */
    default List<DispatcherQueue> searchAll(String group, Destination destination) {
        if (DestinationGroups.isDefault(group)) {
            return searchAll(destination);
        }
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + " has no destination group " + group);
    }

    boolean exists(Destination destination);

    void remove(Destination destination);

    /**
     * Removes the queue only while it is still the one registered for its destination.
     *
     * <p>Deleting by destination alone can take out a queue created since the caller looked
     * one up. A caller that holds the queue it means to delete passes it here, and a
     * {@code false} result says a newer queue now serves that destination. The queue carries
     * its own group and destination, so this reaches any group.</p>
     *
     * @return {@code true} when the queue was present and removed
     */
    boolean remove(DispatcherQueue expected);

    /**
     * Sets the listener told about every queue this path finder creates or removes.
     *
     * <p>Queues that already exist are reported to the listener as created, so a queue made
     * before the listener arrived is not left out.</p>
     */
    void listen(DispatcherQueueListener listener);
}
