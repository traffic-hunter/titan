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

import io.netty.buffer.ByteBuf;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.checkerframework.checker.mustcall.qual.NotOwning;
import org.checkerframework.common.returnsreceiver.qual.This;
import org.traffichunter.titan.core.util.Assert;

/**
 * Internal {@link Buffer} wrapper backed by a Netty {@link ByteBuf}.
 *
 * <p>{@link BufferAllocator} implementations choose and allocate the underlying storage.
 * This wrapper delegates primitive access, reader/writer indexes, slicing, copying, and reference
 * counting to that storage. Growing a buffer preserves its heap or direct memory type.</p>
 *
 * <p>The class is package-private so callers cannot bypass {@link Buffer#heap()} and
 * {@link Buffer#direct()} when creating buffers.</p>
 *
 * @author yungwang-o
 */
final class InternalBuffer implements Buffer {

    private ByteBuf buf;

    InternalBuffer(final ByteBuf buf) {
        this.buf = buf;
    }

    @Override
    public ByteBuffer byteBuffer() {
        return Objects.requireNonNull(buf.nioBuffer(), "Buffer is null!!");
    }

    @Override
    public ByteBuf byteBuf() {
        return Objects.requireNonNull(buf, "Buffer is null!!");
    }

    @Override
    public void release() {
        if (buf.refCnt() == 0) {
            throw new IllegalStateException("Buffer has been released!");
        }

        buf.release();
    }

    @Override
    public Buffer retain() {
        ByteBuf retain = buf.retain();
        return retain == buf ? this : new InternalBuffer(retain);
    }

    @Override
    public byte getByte(final int idx) {
        return buf.getByte(idx);
    }

    @Override
    public byte[] getBytes() {
        final byte[] array = new byte[this.length()];
        buf.getBytes(0, array);
        return array;
    }

    @Override
    public byte[] getBytes(final int idx, final byte[] dst) {
        buf.getBytes(idx, dst);
        return dst;
    }

    @Override
    public byte[] getBytes(final int start, final int length) {
        Assert.checkArgument(length > 0,"invalid range: length <= 0");
        final byte[] array = new byte[length];
        buf.getBytes(start, array, 0, length);
        return array;
    }

    @Override
    public short getUnsignedByte(final int idx) {
        return buf.getUnsignedByte(idx);
    }

    @Override
    public boolean getBoolean(final int idx) {
        return buf.getBoolean(idx);
    }

    @Override
    public short getShort(final int idx) {
        return buf.getShort(idx);
    }

    @Override
    public int getUnsignedShort(final int idx) {
        return buf.getUnsignedShort(idx);
    }

    @Override
    public int getUnsignedShortLE(final int idx) {
        return buf.getUnsignedShortLE(idx);
    }

    @Override
    public int getInt(final int idx) {
        return buf.getInt(idx);
    }

    @Override
    public int getIntLE(final int idx) {
        return buf.getIntLE(idx);
    }

    @Override
    public long getUnsignedInt(final int idx) {
        return buf.getUnsignedInt(idx);
    }

    @Override
    public long getUnsignedIntLE(final int idx) {
        return buf.getUnsignedIntLE(idx);
    }

    @Override
    public long getLong(final int idx) {
        return buf.getLong(idx);
    }

    @Override
    public int getMedium(final int idx) {
        return buf.getMedium(idx);
    }

    @Override
    public int getMediumLE(final int idx) {
        return buf.getMediumLE(idx);
    }

    @Override
    public int getUnsignedMedium(final int idx) {
        return buf.getUnsignedMedium(idx);
    }

    @Override
    public int getUnsignedMediumLE(final int idx) {
        return buf.getUnsignedMediumLE(idx);
    }

    @Override
    public String getString(final int start, final int length, final Charset charset) {
        final byte[] bytes = getBytes(start, length);
        return new String(bytes, charset);
    }

    @Override
    public Buffer getBuffer(final int start, final int length) {
        ByteBuf copy = allocateLike(length);
        copy.writeBytes(buf, start, length);
        return new InternalBuffer(copy);
    }

    @Override
    public @This Buffer setByte(final int idx, final byte value) {
        buf.setByte(idx, value);
        return this;
    }

    @Override
    public @This Buffer setUnsignedByte(final int idx, final short value) {
        buf.setByte(idx, value);
        return this;
    }

    @Override
    public @This Buffer setBytes(final int idx, final ByteBuffer value) {
        buf.setBytes(idx, value);
        return this;
    }

    @Override
    public @This Buffer setBytes(final int idx, final byte[] value) {
        buf.setBytes(idx, value);
        return this;
    }

    @Override
    public @This Buffer setBytes(final int idx, final byte[] value, final int offset, final int length) {
        buf.setBytes(idx, value, offset, length);
        return this;
    }

    @Override
    public @This Buffer setBoolean(final int idx, final boolean value) {
        buf.setBoolean(idx, value);
        return this;
    }

    @Override
    public @This Buffer setShort(final int idx, final short value) {
        buf.setShort(idx, value);
        return this;
    }

    @Override
    public @This Buffer setShortLE(final int idx, final short value) {
        buf.setShortLE(idx, value);
        return this;
    }

    @Override
    public @This Buffer setInt(final int idx, final int value) {
        buf.setInt(idx, value);
        return this;
    }

    @Override
    public @This Buffer setIntLE(final int idx, final int value) {
        buf.setIntLE(idx, value);
        return this;
    }

    @Override
    public @This Buffer setLong(final int idx, final long value) {
        buf.setLong(idx, value);
        return this;
    }

    @Override
    public @This Buffer setLongLE(final int idx, final long value) {
        buf.setLongLE(idx, value);
        return this;
    }

    @Override
    public @This Buffer setBuffer(final int idx, final Buffer buffer) {
        InternalBuffer internal = (InternalBuffer) buffer;
        ByteBuf buf = internal.buf;
        this.buf.setBytes(idx, buf, buf.readerIndex(), buf.readableBytes());
        return this;
    }

    @Override
    public @This Buffer setBuffer(final int idx, final Buffer buffer, final int offset, final int length) {
        InternalBuffer internal = (InternalBuffer) buffer;
        ByteBuf buf = internal.buf;
        this.buf.setBytes(idx, buf, buf.readerIndex() + offset, length);
        return this;
    }

    @Override
    public @This Buffer accumulateByte(final byte value) {
        buf.writeByte(value);
        return this;
    }

    @Override
    public @This Buffer accumulateUnsignedByte(final short value) {
        buf.writeByte(value);
        return this;
    }

    @Override
    public @This Buffer accumulateBoolean(final boolean value) {
        buf.writeBoolean(value);
        return this;
    }

    @Override
    public @This Buffer accumulateBytes(final byte[] value) {
        buf.writeBytes(value);
        return this;
    }

    @Override
    public @This Buffer accumulateBytes(final byte[] value, final int offset, final int length) {
        buf.writeBytes(value, offset, length);
        return this;
    }

    @Override
    public @This Buffer accumulateShort(final short value) {
        buf.writeShort(value);
        return this;
    }

    @Override
    public @This Buffer accumulateUnsignedShort(final int value) {
        buf.writeShort(value);
        return this;
    }

    @Override
    public @This Buffer accumulateShortLE(final short value) {
        buf.writeShortLE(value);
        return this;
    }

    @Override
    public @This Buffer accumulateUnsignedShortLE(final int value) {
        buf.writeShortLE(value);
        return this;
    }

    @Override
    public @This Buffer accumulateInt(final int value) {
        buf.writeInt(value);
        return this;
    }

    @Override
    public @This Buffer accumulateUnsignedInt(final long value) {
        buf.writeInt((int) value);
        return this;
    }

    @Override
    public @This Buffer accumulateIntLE(final int value) {
        buf.writeIntLE(value);
        return this;
    }

    @Override
    public @This Buffer accumulateUnsignedIntLE(final long value) {
        buf.writeIntLE((int) value);
        return this;
    }

    @Override
    public @This Buffer accumulateLong(final long value) {
        buf.writeLong(value);
        return this;
    }

    @Override
    public @This Buffer accumulateLongLE(final long value) {
        buf.writeLongLE(value);
        return this;
    }

    @Override
    public @This Buffer accumulateMedium(final int value) {
        buf.writeMedium(value);
        return this;
    }

    @Override
    public @This Buffer accumulateMediumLE(final int value) {
        buf.writeMediumLE(value);
        return this;
    }

    @Override
    public @This Buffer accumulateString(final String str) {
        return accumulateString(str, StandardCharsets.UTF_8);
    }

    @Override
    public @This Buffer accumulateString(final String str, final Charset charset) {
        byte[] bytes = str.getBytes(charset);
        ensureBufferAccumulation(bytes.length);
        buf.writeBytes(bytes);
        return this;
    }

    @Override
    public @This Buffer accumulateBuffer(final Buffer buffer) {
        InternalBuffer internal = (InternalBuffer) buffer;
        ByteBuf buf = internal.buf;
        this.buf.writeBytes(buf, buf.readerIndex(), buf.readableBytes());
        return this;
    }

    @Override
    public @This Buffer accumulateBuffer(final Buffer buffer, final int offset, final int length) {
        InternalBuffer internal = (InternalBuffer) buffer;
        ByteBuf buf = internal.buf;
        int start = buf.readerIndex() + offset;
        this.buf.writeBytes(buf, start, length);
        return this;
    }

    @Override
    public Buffer copy() {
        return new InternalBuffer(buf.copy());
    }

    @Override
    public @NotOwning Buffer slice() {
        return view(buf.slice());
    }

    @Override
    public Buffer retainSlice() {
        return new InternalBuffer(buf.retainedSlice());
    }

    @Override
    public @NotOwning Buffer slice(int start, int length) {
        return view(buf.slice(start, length));
    }

    @Override
    public Buffer retainSlice(int start, int length) {
        return new InternalBuffer(buf.retainedSlice(start, length));
    }

    @Override
    public @NotOwning Buffer readSlice(int length) {
        return view(buf.readSlice(length));
    }

    @Override
    public Buffer readRetainedSlice(int length) {
        return new InternalBuffer(buf.readRetainedSlice(length));
    }

    // A non-retained view shares the parent's reference, so releasing it is the parent's job.
    @SuppressWarnings("resourceleak")
    private static @NotOwning Buffer view(ByteBuf view) {
        return new InternalBuffer(view);
    }

    @Override
    public @This Buffer skipBytes(int length) {
        buf.skipBytes(length);
        return this;
    }

    @Override
    public @This Buffer expand(int size) {
        buf.ensureWritable(size);
        return this;
    }

    @Override
    public boolean isReadable() {
        return buf.isReadable();
    }

    @Override
    public boolean isWritable() {
        return buf.isWritable();
    }

    @Override
    public boolean isWriteable(int size) {
        return buf.isWritable(size);
    }

    @Override
    public int maxCapacity() {
        return buf.maxCapacity();
    }

    @Override
    public int capacity() {
        return buf.capacity();
    }

    @Override
    public int indexOf(int fromIndex, int toIndex, char value) {
        return buf.indexOf(fromIndex, toIndex, (byte) value);
    }

    @Override
    public int indexOf(int fromIndex, int toIndex, byte value) {
        return buf.indexOf(fromIndex, toIndex, value);
    }

    @Override
    public int length() {
        return buf.readableBytes();
    }

    @Override
    public String toString() {
        return buf.toString(StandardCharsets.UTF_8);
    }

    @Override
    public String toString(final Charset charset) {
        return buf.toString(charset);
    }

    @Override
    public void clear() {
        buf.clear();
    }

    @Override
    public boolean canAllocate(int size) {
        return buf.writerIndex() > buf.maxCapacity() - size;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof InternalBuffer that)) {
            return false;
        }
        return Objects.equals(buf, that.buf);
    }

    @Override
    public int hashCode() {
        if (buf == null) {
            return 0;
        }

        return buf.hashCode();
    }

    private void ensureBufferAccumulation(final int length) {
        final int curBufIndex = buf.writerIndex() + length;
        if (curBufIndex > buf.maxCapacity()) {
            reAlloc(curBufIndex);
        }
    }

    private void reAlloc(final int capacity) {
        ByteBuf previous = buf;
        ByteBuf replacement = allocateLike(capacity);
        boolean replaced = false;
        try {
            replacement.writeBytes(previous, previous.readerIndex(), previous.readableBytes());
            buf = replacement;
            replaced = true;
        } finally {
            if (replaced) {
                previous.release();
            } else {
                replacement.release();
            }
        }
    }

    private ByteBuf allocateLike(int capacity) {
        return buf.isDirect()
                ? buf.alloc().directBuffer(capacity)
                : buf.alloc().heapBuffer(capacity);
    }
}
