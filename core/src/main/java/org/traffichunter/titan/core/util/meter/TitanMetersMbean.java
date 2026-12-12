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
package org.traffichunter.titan.core.util.meter;

import javax.management.Attribute;
import javax.management.AttributeList;
import javax.management.AttributeNotFoundException;
import javax.management.DynamicMBean;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanInfo;
import javax.management.ReflectionException;

/**
 * Read-only JMX view of a {@link TitanMeters}. Each meter is a {@code long} attribute named by its id.
 *
 * @author yun
 */
final class TitanMetersMbean implements DynamicMBean {

    private final TitanMeters meters;

    TitanMetersMbean(TitanMeters meters) {
        this.meters = meters;
    }

    @Override
    public Object getAttribute(String attribute) throws AttributeNotFoundException {
        Meter meter = meters.meter(attribute);
        if (meter == null) {
            throw new AttributeNotFoundException("No meter " + attribute);
        }
        return meter.value();
    }

    @Override
    public AttributeList getAttributes(String[] attributes) {
        AttributeList values = new AttributeList();
        for (String attribute : attributes) {
            Meter meter = meters.meter(attribute);
            if (meter != null) {
                values.add(new Attribute(attribute, meter.value()));
            }
        }
        return values;
    }

    @Override
    public void setAttribute(Attribute attribute) throws AttributeNotFoundException {
        throw new AttributeNotFoundException("Meter " + attribute.getName() + " is read-only");
    }

    @Override
    public AttributeList setAttributes(AttributeList attributes) {
        return new AttributeList();
    }

    @Override
    public Object invoke(String actionName, Object[] params, String[] signature) throws ReflectionException {
        throw new ReflectionException(new NoSuchMethodException(actionName), "Meters have no operations");
    }

    @Override
    public MBeanInfo getMBeanInfo() {
        // Built on each call so meters registered after the MBean still show up.
        MBeanAttributeInfo[] attributes = meters.meters().stream()
                .map(meter -> new MBeanAttributeInfo(meter.id(), "long", meter.description(), true, false, false))
                .toArray(MBeanAttributeInfo[]::new);
        return new MBeanInfo(TitanMeters.class.getName(), "Titan meters", attributes, null, null, null);
    }
}
