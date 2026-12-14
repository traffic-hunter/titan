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
package org.traffichunter.titan.core.util.buffer;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.util.Clearable;

/**
 * Accumulates incoming buffers across multiple read events.
 *
 * <p>Codecs use this when protocol frames can be split across multiple socket reads. The
 * accumulator owns an internal buffer and enforces a maximum accumulated size so malformed or
 * incomplete input cannot grow memory without bound.</p>
 *
 * @author yun
 */
@NullMarked
@Deprecated(since = "0.7.2", forRemoval = true)
// Kept unchecked until removal: its buffer lives in a field until release().
@SuppressWarnings("resourceleak")
public final class BufferAccumulator implements Clearable {

    private @Nullable Buffer accumulator;
    private final int maxAccumulatedSize;

    public BufferAccumulator() {
        this(Buffers.DEFAULT_MAX_CAPACITY);
    }

    public BufferAccumulator(int maxAccumulatedSize) {
        this.maxAccumulatedSize = maxAccumulatedSize;
        this.accumulator = Buffer.heap().alloc(Buffers.DEFAULT_INITIAL_CAPACITY, maxAccumulatedSize);
    }

    /**
     * Accumulates the given buffer into the internal buffer.
     *
     * @param buffer the buffer to accumulate
     * @throws IllegalStateException if accumulated size exceeds max capacity
     */
    public void accumulate(Buffer buffer) {
        if (!buffer.hasRemaining()) {
            return;
        }
        if (accumulator == null) {
            throw new IllegalStateException("Accumulator is empty");
        }

        int incomingLength = buffer.length();
        int currentLength = accumulator.length();

        if (currentLength + incomingLength > maxAccumulatedSize) {
            throw new IllegalStateException(
                "Buffer accumulation exceeds max capacity: " +
                (currentLength + incomingLength) + " > " + maxAccumulatedSize
            );
        }

        accumulator.accumulateBuffer(buffer);
    }

    /**
     * Returns the accumulated buffer without removing it.
     *
     * @return the accumulated buffer
     */
    public @Nullable Buffer get() {
        return accumulator;
    }

    /**
     * Returns the number of accumulated bytes.
     *
     * @return number of bytes in the accumulator
     */
    public int size() {
        if (accumulator == null) {
            return -1;
        }

        return accumulator.length();
    }

    /**
     * Checks if the accumulator has any data.
     *
     * @return true if accumulator has data
     */
    public boolean hasData() {
        if (accumulator == null) {
            throw new IllegalStateException("Accumulator is empty");
        }
        return accumulator.hasRemaining();
    }

    /**
     * Checks if the accumulator is empty.
     *
     * @return true if accumulator is empty
     */
    public boolean isEmpty() {
        return !hasData();
    }

    /**
     * Reads and removes the specified number of bytes from the accumulator.
     * Returns a slice of the accumulated data.
     *
     * @param length number of bytes to read
     * @return a retained slice of the requested bytes, sharing storage with the accumulator
     * @throws IllegalArgumentException if length exceeds available bytes
     */
    public Buffer read(int length) {
        if (accumulator == null) {
            throw new IllegalStateException("Accumulator is empty");
        }
        if (length > accumulator.length()) {
            throw new IllegalArgumentException(
                "Cannot read " + length + " bytes, only " + accumulator.length() + " available"
            );
        }

        return accumulator.readRetainedSlice(length);
    }

    /**
     * Reads and removes all accumulated data.
     *
     * @return a buffer containing all accumulated data
     */
    public Buffer readAll() {
        if (accumulator == null) {
            throw new IllegalStateException("Accumulator is empty");
        }
        Buffer result = accumulator.retainSlice();
        clear();
        return result;
    }

    /**
     * Clears the accumulator and resets it to initial state.
     */
    @Override
    public void clear() {
        if (accumulator != null) {
            accumulator.release();
        }
        accumulator = Buffer.heap().alloc(Buffers.DEFAULT_INITIAL_CAPACITY, maxAccumulatedSize);
    }

    /**
     * Releases resources held by the accumulator.
     */
    public void release() {
        if (accumulator != null) {
            accumulator.release();
            accumulator = null;
        }
    }
}
