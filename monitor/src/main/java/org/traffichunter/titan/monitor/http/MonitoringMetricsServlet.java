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
package org.traffichunter.titan.monitor.http;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Serves the metrics for a Prometheus scrape.
 *
 * @author yun
 */
final class MonitoringMetricsServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(MonitoringMetricsServlet.class);

    private final PrometheusText text;
    private final MonitoringAuthorization authorization;

    MonitoringMetricsServlet(PrometheusText text, MonitoringAuthorization authorization) {
        this.text = text;
        this.authorization = authorization;
    }

    // The servlet container owns the response writer and closes it.
    @Override
    @SuppressWarnings("resourceleak")
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!authorization.permit(request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        String body;
        try {
            body = text.write();
        } catch (RuntimeException e) {
            // A failed scrape shows as up == 0, which beats a response with half the values.
            log.warn("Failed to collect metrics for a Prometheus scrape", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(PrometheusText.CONTENT_TYPE);
        response.getWriter().write(body);
    }
}
