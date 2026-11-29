/*
 * Copyright 2024 traffic-hunter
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
package org.traffichunter.titan.monitor.model;

import org.traffichunter.titan.monitor.jmx.ThreshHold;

/**
 * @author yungwang-o
 */
public record HeapMetricModel(

        long init,

        long used,

        long committed,

        long max

) implements MetricModel, ThreshHold {

    public static HeapMetricModelBuilder builder() {
        return new HeapMetricModelBuilder();
    }

    @Override
    public boolean isCheckThreshold(final double factor) {
        if (this.max() <= 0) {
            return false;
        }

        double usageRate = (double) this.used() / this.max();
        return usageRate > factor;
    }

    public static final class HeapMetricModelBuilder {

        private long init;
        private long used;
        private long committed;
        private long max;

        private HeapMetricModelBuilder() {
        }

        public HeapMetricModelBuilder init(long value) {
            this.init = value;
            return this;
        }

        public HeapMetricModelBuilder used(long value) {
            this.used = value;
            return this;
        }

        public HeapMetricModelBuilder committed(long value) {
            this.committed = value;
            return this;
        }

        public HeapMetricModelBuilder max(long value) {
            this.max = value;
            return this;
        }

        public HeapMetricModel build() {
            return new HeapMetricModel(init, used, committed, max);
        }
    }
}
