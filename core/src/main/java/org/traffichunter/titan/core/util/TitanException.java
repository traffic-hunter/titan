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
package org.traffichunter.titan.core.util;

import org.jspecify.annotations.Nullable;
import org.slf4j.helpers.MessageFormatter;

/**
 * @author yun
 */
public class TitanException extends RuntimeException {

    public TitanException() {
       super();
    }

    public TitanException(String message, Object ...args) {
       super(MessageFormatter.basicArrayFormat(message, args));
    }

    public TitanException(String message) {
       super(message);
    }

    public TitanException(@Nullable String message, @Nullable Throwable cause) {
       super(message, cause);
    }

    public TitanException(Throwable cause) {
       super(cause);
    }

    protected TitanException(String message, @Nullable Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
       super(message, cause, enableSuppression, writableStackTrace);
    }
}
