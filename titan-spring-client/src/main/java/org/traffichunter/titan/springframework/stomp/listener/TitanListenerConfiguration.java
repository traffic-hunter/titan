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
package org.traffichunter.titan.springframework.stomp.listener;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.converter.SmartMessageConverter;
import org.springframework.messaging.handler.invocation.HandlerMethodArgumentResolverComposite;
import org.traffichunter.titan.springframework.stomp.beans.TitanListenerAnnotationBeanPostProcessor;
import org.traffichunter.titan.springframework.stomp.factory.SimpleTitanListenerContainerFactory;
import org.traffichunter.titan.springframework.stomp.factory.TitanListenerContainerFactory;
import org.traffichunter.titan.springframework.stomp.messaging.converter.TitanMessageConverters;
import org.traffichunter.titan.springframework.stomp.messaging.resolver.TitanPayloadHandlerMethodArgumentResolver;
import org.traffichunter.titan.springframework.stomp.messaging.resolver.TitanStompHandlerMethodArgumentResolver;

/**
 * Spring configuration for annotation-driven Titan listeners.
 * Registers endpoint discovery, listener container factory, and argument resolvers.
 * Imported by {@code @EnableTitan}.
 *
 * @author yun
 */
@Configuration
public class TitanListenerConfiguration {

    @Bean
    TitanListenerEndpointRegistry titanListenerEndpointRegistry() {
        return new TitanListenerEndpointRegistry();
    }

    @Bean
    TitanListenerAnnotationBeanPostProcessor titanListenerAnnotationBeanPostProcessor(TitanListenerEndpointRegistry registry) {
        return new TitanListenerAnnotationBeanPostProcessor(registry);
    }

    @Bean
    public SmartMessageConverter titanMessageConverter() {
        return TitanMessageConverters.create();
    }

    @Bean
    public HandlerMethodArgumentResolverComposite titanResolverComposite(SmartMessageConverter converter) {
        HandlerMethodArgumentResolverComposite c = new HandlerMethodArgumentResolverComposite();
        c.addResolver(new TitanStompHandlerMethodArgumentResolver(converter));
        c.addResolver(new TitanPayloadHandlerMethodArgumentResolver(converter));
        return c;
    }

    @Bean
    public TitanListenerContainerFactory<?> titanListenerContainerFactory(SmartMessageConverter converter) {
        SimpleTitanListenerContainerFactory factory = new SimpleTitanListenerContainerFactory();
        factory.setArgumentResolvers(
                new TitanStompHandlerMethodArgumentResolver(converter),
                new TitanPayloadHandlerMethodArgumentResolver(converter)
        );
        return factory;
    }
}
