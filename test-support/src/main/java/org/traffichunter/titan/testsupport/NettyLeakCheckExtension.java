/*
 * Copyright 2026 traffic-hunter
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
package org.traffichunter.titan.testsupport;

import io.netty.buffer.PooledByteBufAllocator;
import java.util.List;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Fails a test class when a {@code ByteBuf} was garbage-collected without being released.
 *
 * <p>Netty only notices a leak after the GC has collected the buffer and a later allocation is
 * tracked, so this runs a few GC rounds and allocates once after each. A leak from an earlier
 * class whose work was still running can surface here as well.</p>
 *
 * @author yun
 */
public final class NettyLeakCheckExtension implements AfterAllCallback {

    private static final int GC_ROUNDS = 5;

    @Override
    public void afterAll(ExtensionContext context) throws InterruptedException {
        for (int i = 0; i < GC_ROUNDS; i++) {
            System.gc();
            Thread.sleep(20);
            PooledByteBufAllocator.DEFAULT.heapBuffer(1).release();
        }

        List<String> leaks = RecordingLeakDetector.drain();
        if (!leaks.isEmpty()) {
            throw new AssertionError(leaks.size() + " ByteBuf leak(s) found after "
                    + context.getDisplayName() + ". The first one:" + leaks.getFirst());
        }
    }
}
