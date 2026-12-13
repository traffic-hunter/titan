/**
 * Process-wide counters and gauges that Titan modules record into.
 *
 * <p>The monitor snapshot, JMX and the OpenTelemetry export all read the same meters. The
 * types are public so other Titan modules can record; they are not a stable application API.</p>
 */
@NullMarked
package org.traffichunter.titan.core.util.management.instrument;

import org.jspecify.annotations.NullMarked;
