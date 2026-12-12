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
import javax.management.DynamicMBean;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.NotCompliantMBeanException;
import javax.management.ObjectName;
import javax.management.StandardMBean;

/**
 * JMX registration shared by the Titan MBean classes.
 *
 * @author yun
 */
public final class Mbeans {

    private Mbeans() {
    }

    public static ObjectName objectName(String name) {
        try {
            return new ObjectName(name);
        } catch (JMException e) {
            throw new IllegalStateException("Invalid MBean name: " + name, e);
        }
    }

    /** Registers on the platform MBean server unless the name is already taken. */
    public static <T> void register(ObjectName name, T mbean, Class<T> type) {
        register(ManagementFactory.getPlatformMBeanServer(), name, mbean, type);
    }

    /** Registers unless the name is already taken. */
    public static <T> void register(MBeanServer server, ObjectName name, T mbean, Class<T> type) {
        try {
            register(server, name, new StandardMBean(mbean, type));
        } catch (NotCompliantMBeanException e) {
            throw new IllegalStateException("Failed to register MBean: " + name, e);
        }
    }

    /** Registers on the platform MBean server unless the name is already taken. */
    public static void register(ObjectName name, DynamicMBean mbean) {
        register(ManagementFactory.getPlatformMBeanServer(), name, mbean);
    }

    /** Registers unless the name is already taken. */
    public static void register(MBeanServer server, ObjectName name, DynamicMBean mbean) {
        try {
            if (!server.isRegistered(name)) {
                server.registerMBean(mbean, name);
            }
        } catch (JMException e) {
            throw new IllegalStateException("Failed to register MBean: " + name, e);
        }
    }

    public static void unregister(MBeanServer server, ObjectName name) {
        try {
            if (server.isRegistered(name)) {
                server.unregisterMBean(name);
            }
        } catch (JMException e) {
            throw new IllegalStateException("Failed to unregister MBean: " + name, e);
        }
    }
}
