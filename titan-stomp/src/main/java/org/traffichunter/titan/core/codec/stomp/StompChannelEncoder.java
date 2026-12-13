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

import org.checkerframework.checker.mustcall.qual.Owning;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.codec.ChannelEncoder;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * Forwards serialized STOMP bytes through the outbound channel chain.
 *
 * <p>{@link StompFrame#toBuffer()} serializes the frame before this handler runs.</p>
 *
 * @author yun
 */
public class StompChannelEncoder extends ChannelEncoder {

    @Override
    protected @Nullable Buffer encode(NetChannel channel, @Owning Buffer buffer) {
        return buffer;
    }
}
