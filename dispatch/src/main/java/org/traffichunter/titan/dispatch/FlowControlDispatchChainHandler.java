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

import org.traffichunter.titan.core.resilience.flowcontrol.Damper;
import org.traffichunter.titan.core.resilience.flowcontrol.DamperStatus;
import org.traffichunter.titan.core.resilience.flowcontrol.FlowControlRejectException;

/**
 * @author yun
 */
public class FlowControlDispatchChainHandler implements DispatchChainHandler {

    private final Damper damper;
    private final DispatchMetrics metrics;

    public FlowControlDispatchChainHandler(Damper damper) {
        this(damper, DispatchMetrics.global());
    }

    FlowControlDispatchChainHandler(Damper damper, DispatchMetrics metrics) {
        this.damper = damper;
        this.metrics = metrics;
    }

    @Override
    public DispatchChain handle(DispatchContext context, DispatchChain chain) {
        if (damper.regulate() == DamperStatus.CLOSED) {
            metrics.recordFlowControlRefused();
            throw new FlowControlRejectException();
        }

        return chain.next(context);
    }
}
