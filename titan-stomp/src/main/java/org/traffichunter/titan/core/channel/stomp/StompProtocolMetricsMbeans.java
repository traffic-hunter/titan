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
package org.traffichunter.titan.core.channel.stomp;

import javax.management.ObjectName;
import org.traffichunter.titan.core.util.management.Mbeans;

/**
 * Registers the process-wide STOMP protocol metrics with JMX.
 *
 * @author yun
 */
public final class StompProtocolMetricsMbeans {

    public static final String OBJECT_NAME = "org.traffichunter.titan:type=Stomp";

    private StompProtocolMetricsMbeans() {
    }

    public static ObjectName objectName() {
        return Mbeans.objectName(OBJECT_NAME);
    }

    static void register(StompProtocolMetricsMbean metrics) {
        Mbeans.register(objectName(), metrics, StompProtocolMetricsMbean.class);
    }
}
