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

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import io.netty.buffer.ByteBuf;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import org.checkerframework.checker.mustcall.qual.InheritableMustCall;
import org.checkerframework.checker.mustcall.qual.NotOwning;
import org.checkerframework.common.returnsreceiver.qual.This;
import org.traffichunter.titan.core.util.Clearable;

/**
 * Reference-counted byte buffer used inside Titan codecs and transports.
 *
 * <p>{@code Buffer} wraps Netty's {@link ByteBuf}, so other Titan code can use buffers without
 * calling Netty APIs directly. It uses separate reader and writer indexes:
 * read operations consume or inspect readable bytes, and {@code accumulate*} operations append
 * bytes at the writer index.</p>
 *
 * <p>Every buffer returned by an allocator owns one reference to its underlying {@link ByteBuf}.
 * The owner must either call {@link #release()} exactly once or transfer that reference to an API
 * whose contract takes ownership. Passing a buffer to a borrowing API does not transfer that
 * responsibility.</p>
 *
 * <p>Use {@link #heap()} for short-lived codec and protocol processing. Use {@link #direct()} only
 * where native I/O benefits from direct memory, such as socket reads and TLS packet processing.
 * Messages stored by queues and fanout use byte arrays rather than {@code Buffer}, so their
 * lifetime is managed by the JVM.</p>
 *
 * <p>Non-retained slices share both storage and reference count with their parent. Use retained
 * slice operations only when a view must outlive the current call, and release that retained
 * reference when it is no longer needed.</p>
 *
 * @author yungwang-o
 */
@InheritableMustCall("release")
public interface Buffer extends Clearable {

    /**
     * Returns the shared pooled allocator for short-lived heap buffers.
     *
     * <p>Heap buffers remain reference-counted and must be released even though their storage is
     * located in JVM heap memory.</p>
     */
    static BufferAllocator heap() {
        return BufferAllocators.HEAP;
    }

    /**
     * Returns the shared pooled allocator for native transport buffers.
     *
     * <p>Prefer this allocator at socket and TLS boundaries. Application state and queued message
     * payloads should not retain direct buffers.</p>
     */
    static BufferAllocator direct() {
        return BufferAllocators.DIRECT;
    }

    /**
     * Wraps an existing {@link ByteBuf} without retaining it.
     *
     * <p>The returned wrapper represents the reference already owned by the supplied buffer. The
     * caller must not release both objects as if they owned independent references.</p>
     */
    static Buffer buffer(final ByteBuf buffer) {
        return new InternalBuffer(buffer);
    }

    /**
     * Returns a shared NIO view over the readable bytes of this buffer.
     *
     * <p>The view has no independent lifetime and must not be used after this buffer is released.</p>
     */
    ByteBuffer byteBuffer();

    /**
     * Exposes a borrowed reference to the underlying Netty buffer for channel I/O and codec
     * internals.
     *
     * <p>Calling this method does not retain the returned buffer.</p>
     */
    ByteBuf byteBuf();

    /**
     * Releases the reference represented by this buffer.
     */
    void release();

    /**
     * Adds one reference to the underlying storage.
     *
     * <p>The returned buffer must eventually be released independently from the original owner.</p>
     */
    Buffer retain();

    byte getByte(int idx);

    byte[] getBytes();

    byte[] getBytes(int idx, byte[] dst);

    byte[] getBytes(int start, int length);

    boolean getBoolean(int idx);

    short getUnsignedByte(int idx);

    short getShort(int idx);

    int getUnsignedShort(int idx);

    int getUnsignedShortLE(int idx);

    int getInt(int idx);

    long getUnsignedInt(int idx);

    int getIntLE(int idx);

    long getUnsignedIntLE(int idx);

    long getLong(int idx);

    int getMedium(int idx);

    int getMediumLE(int idx);

    int getUnsignedMedium(int idx);

    int getUnsignedMediumLE(int idx);

    String getString(int start, int length, Charset charset);

    Buffer getBuffer(int start, int length);

    @CanIgnoreReturnValue
    @This Buffer setByte(int idx, byte value);

    @CanIgnoreReturnValue
    @This Buffer setBytes(int idx, ByteBuffer value);

    @CanIgnoreReturnValue
    @This Buffer setBytes(int idx, byte[] value);

    @CanIgnoreReturnValue
    @This Buffer setBytes(int idx, byte[] value, int offset, int length);

    @CanIgnoreReturnValue
    @This Buffer setUnsignedByte(int idx, short value);

    @CanIgnoreReturnValue
    @This Buffer setBoolean(int idx, boolean value);

    @CanIgnoreReturnValue
    @This Buffer setShort(int idx, short value);

    @CanIgnoreReturnValue
    @This Buffer setShortLE(int idx, short value);

    @CanIgnoreReturnValue
    @This Buffer setInt(int idx, int value);

    @CanIgnoreReturnValue
    @This Buffer setIntLE(int idx, int value);

    @CanIgnoreReturnValue
    @This Buffer setLong(int idx, long value);

    @CanIgnoreReturnValue
    @This Buffer setLongLE(int idx, long value);

    @CanIgnoreReturnValue
    @This Buffer setBuffer(int idx, Buffer buffer);

    @CanIgnoreReturnValue
    @This Buffer setBuffer(int idx, Buffer buffer, int offset, int length);

    @CanIgnoreReturnValue
    @This Buffer accumulateByte(byte value);

    @CanIgnoreReturnValue
    @This Buffer accumulateUnsignedByte(short value);

    @CanIgnoreReturnValue
    @This Buffer accumulateBoolean(boolean value);

    @CanIgnoreReturnValue
    @This Buffer accumulateBytes(byte[] value);

    @CanIgnoreReturnValue
    @This Buffer accumulateBytes(byte[] value, int offset, int length);

    @CanIgnoreReturnValue
    @This Buffer accumulateShort(short value);

    @CanIgnoreReturnValue
    @This Buffer accumulateUnsignedShort(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateShortLE(short value);

    @CanIgnoreReturnValue
    @This Buffer accumulateUnsignedShortLE(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateInt(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateUnsignedInt(long value);

    @CanIgnoreReturnValue
    @This Buffer accumulateIntLE(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateUnsignedIntLE(long value);

    @CanIgnoreReturnValue
    @This Buffer accumulateLong(long value);

    @CanIgnoreReturnValue
    @This Buffer accumulateLongLE(long value);

    @CanIgnoreReturnValue
    @This Buffer accumulateMedium(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateMediumLE(int value);

    @CanIgnoreReturnValue
    @This Buffer accumulateString(String str);

    @CanIgnoreReturnValue
    @This Buffer accumulateString(String str, Charset charset);

    /**
     * Appends another buffer's readable bytes to this buffer.
     */
    @CanIgnoreReturnValue
    @This Buffer accumulateBuffer(Buffer buffer);

    @CanIgnoreReturnValue
    @This Buffer accumulateBuffer(Buffer buffer, int offset, int length);

    default boolean hasRemaining() {
        return length() > 0;
    }

    /**
     * Creates an owned copy with independent storage and reference count.
     */
    @CanIgnoreReturnValue
    Buffer copy();

    /**
     * Creates a non-retained slice sharing storage and reference count with this buffer.
     *
     * <p>The slice must not outlive this buffer.</p>
     */
    @CanIgnoreReturnValue
    @NotOwning Buffer slice();

    /**
     * Creates a retained slice with an independently releasable reference to shared storage.
     */
    @CanIgnoreReturnValue
    Buffer retainSlice();

    @CanIgnoreReturnValue
    @NotOwning Buffer slice(int start, int length);

    @CanIgnoreReturnValue
    Buffer retainSlice(int start, int length);

    /**
     * slice(readerIndex, length)
     * @param length length of slice
     * @return new buffer
     */
    @CanIgnoreReturnValue
    @NotOwning Buffer readSlice(int length);

    @CanIgnoreReturnValue
    Buffer readRetainedSlice(int length);

    @CanIgnoreReturnValue
    @This Buffer skipBytes(int length);

    @CanIgnoreReturnValue
    @This Buffer expand(int size);

    /**
     * @return {@code true} if and only if {@code (this.writerIndex - this.readerIndex)} is greater than {@code 0}.
     */
    boolean isReadable();

    /**
     * @return {@code true} if and only if {@code (this.capacity - this.writerIndex)} is greater than {@code 0}.
     */
    boolean isWritable();

    boolean isWriteable(int size);

    /**
     * @return The maximum allowed capacity of this buffer. This value provides an upper bound on capacity().
     */
    int maxCapacity();

    /**
     * @return The number of bytes (octets) this buffer can contain.
     */
    int capacity();

    int indexOf(int fromIndex, int toIndex, char value);

    int indexOf(int fromIndex, int toIndex, byte value);

    /**
     * @return Number of readable bytes {@code (writerIndex - readerIndex)}
     */
    int length();

    String toString();

    String toString(Charset charset);

    @Deprecated
    boolean canAllocate(int size);
}
