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
package org.traffichunter.titan.springframework.stomp.messaging.converter;

import org.springframework.messaging.converter.ByteArrayMessageConverter;
import org.springframework.messaging.converter.CompositeMessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.converter.SmartMessageConverter;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.util.ClassUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * The converters Titan uses for listener arguments and {@code convertAndSend} payloads.
 * A JSON converter is added when the application has a Jackson that Spring's converters support:
 * Jackson 2 on Spring 6, Jackson 3 or 2 on Spring 7. An application {@code titanMessageConverter}
 * bean replaces this set.
 *
 * @author yun
 */
public final class TitanMessageConverters {

    private TitanMessageConverters() { }

    public static SmartMessageConverter create() {
        List<MessageConverter> converters = new ArrayList<>();
        converters.add(new StompFrameMessageConverter());
        converters.add(new ByteArrayMessageConverter());
        converters.add(new StringMessageConverter());
        addJacksonConverter(converters);

        return new CompositeMessageConverter(converters);
    }

    private static void addJacksonConverter(List<MessageConverter> converters) {
        ClassLoader classLoader = TitanMessageConverters.class.getClassLoader();
        String converterClass;
        if (ClassUtils.isPresent("tools.jackson.databind.ObjectMapper", classLoader)
                && ClassUtils.isPresent(
                "org.springframework.messaging.converter.JacksonJsonMessageConverter",
                classLoader
        )) {
            converterClass = "org.springframework.messaging.converter.JacksonJsonMessageConverter";
        } else if (ClassUtils.isPresent("com.fasterxml.jackson.databind.ObjectMapper", classLoader)) {
            converterClass = "org.springframework.messaging.converter.MappingJackson2MessageConverter";
        } else {
            return;
        }

        try {
            Class<?> type = ClassUtils.forName(converterClass, classLoader);
            converters.add((MessageConverter) type.getDeclaredConstructor().newInstance());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to create Jackson message converter", e);
        }
    }
}
