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

import java.lang.management.ManagementFactory;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import javax.management.StandardMBean;

/**
 * Registers process-wide dispatch metrics with JMX.
 *
 * @author yun
 */
public final class DispatchMetricsMbeans {

    public static final String OBJECT_NAME = "org.traffichunter.titan:type=Dispatch";

    private DispatchMetricsMbeans() {
    }

    public static ObjectName objectName() {
        try {
            return new ObjectName(OBJECT_NAME);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid dispatch MBean name", e);
        }
    }

    static void register(DispatchMetricsMbean metrics) {
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = objectName();
        try {
            if (!server.isRegistered(name)) {
                server.registerMBean(new StandardMBean(metrics, DispatchMetricsMbean.class), name);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register dispatch MBean", e);
        }
    }
}
