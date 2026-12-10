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
package org.traffichunter.titan.core.util.management;

import java.lang.management.ManagementFactory;
import javax.management.MBeanServer;
import javax.management.ObjectName;

/**
 * Registers the process-wide channel write buffer metrics MBean.
 *
 * @author yun
 */
public final class ChannelWriteBufferMbeans {

    public static final String DOMAIN = "org.traffichunter.titan";
    public static final String TYPE = "ChannelWriteBuffer";

    public static ObjectName objectName(String group) {
        return Mbeans.objectName(DOMAIN + ":type=" + TYPE + ",group=" + ObjectName.quote(group));
    }

    public static ObjectName objectNamePattern() {
        return Mbeans.objectName(DOMAIN + ":type=" + TYPE + ",*");
    }

    public static ObjectName register(String group, ChannelWriteBufferMbean metrics) {
        return register(ManagementFactory.getPlatformMBeanServer(), group, metrics);
    }

    public static ObjectName register(MBeanServer server, String group, ChannelWriteBufferMbean metrics) {
        ObjectName name = objectName(group);
        Mbeans.register(server, name, metrics, ChannelWriteBufferMbean.class);
        return name;
    }

    public static void unregister(ObjectName name) {
        unregister(ManagementFactory.getPlatformMBeanServer(), name);
    }

    public static void unregister(MBeanServer server, ObjectName name) {
        Mbeans.unregister(server, name);
    }

    private ChannelWriteBufferMbeans() {
    }
}
