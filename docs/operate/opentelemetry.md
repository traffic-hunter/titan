# OpenTelemetry metrics

Titan can push its runtime metrics to an OpenTelemetry collector over OTLP. The
exporter is part of the standalone server and stays off until you turn it on.
Prometheus can also [scrape the same metrics](prometheus.md) from the HTTP
monitor without a collector.

## Enable the exporter

```yaml
titan:
  monitor:
    otel:
      enabled: true
```

This switch does not depend on `titan.monitor.enabled`. That key starts the
local HTTP monitor; `titan.monitor.otel.enabled` starts the OTLP exporter. You
can run either one alone or both together.

The exporter lives in the `titan-monitor-otel` module. If the switch is on but
that JAR is not on the classpath, Titan logs a warning at startup and runs
without exporting.

## Point it at a collector

Everything other than the switch comes from the standard OpenTelemetry
environment variables (or the matching `otel.*` system properties):

```bash
OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4318 \
OTEL_METRIC_EXPORT_INTERVAL=15000 \
OTEL_RESOURCE_ATTRIBUTES=deployment.environment=prod \
java -jar titan-server-0.9.2.jar
```

Titan sets these defaults. A value you set yourself takes precedence.

| Setting | Titan default |
| --- | --- |
| `otel.metrics.exporter` | `otlp` |
| `otel.exporter.otlp.protocol` | `http/protobuf` |
| `otel.service.name` | `titan` |
| `service.version` resource attribute | The server JAR version |
| `otel.traces.exporter`, `otel.logs.exporter` | `none` |

The OpenTelemetry default export interval is 60 seconds. If the collector cannot
be reached, the exporter logs the failure and tries again on the next interval.
Titan keeps serving traffic either way. An invalid `OTEL_*` value, such as an
unknown exporter name, fails startup: Titan closes everything it had started
and the standalone server exits with status 1.

## Metrics

Every value is a total for the whole process. Titan does not split metrics by
destination, group, session, or server, so the number of series stays fixed.
Per-queue detail is still available from `/monitor/snapshot` and the CLI.

| Name | Type | Unit | Meaning |
| --- | --- | --- | --- |
| `titan.channel.write.buffer.count` | UpDownCounter | `{buffer}` | Open channel write buffers |
| `titan.channel.write.pending.bytes` | UpDownCounter | `By` | Bytes waiting to be written to sockets |
| `titan.channel.write.non_writable.count` | UpDownCounter | `{buffer}` | Write buffers above their high watermark |
| `titan.delivery.skipped` | Counter | `{message}` | Deliveries skipped because the subscriber channel was not writable |
| `titan.queue.count` | UpDownCounter | `{queue}` | Destination queues |
| `titan.queue.paused.count` | UpDownCounter | `{queue}` | Queues refusing new messages |
| `titan.queue.pending.messages` | UpDownCounter | `{message}` | Messages waiting in all queues |
| `titan.queue.pending.bytes` | UpDownCounter | `By` | Payload bytes waiting in all queues |
| `titan.connection.count` | UpDownCounter | `{connection}` | Open STOMP connections, with or without CONNECT |
| `titan.connection.accepted` | Counter | `{connection}` | STOMP connections accepted |
| `titan.connection.closed` | Counter | `{connection}` | STOMP connections closed |
| `titan.session.count` | UpDownCounter | `{session}` | Open STOMP connections that completed CONNECT |
| `titan.subscription.count` | UpDownCounter | `{subscription}` | Active STOMP subscriptions |
| `titan.message.received` | Counter | `{message}` | Messages a destination queue accepted |
| `titan.message.refused` | Counter | `{message}` | Messages refused before reaching a queue, by `reason` |
| `titan.message.dispatched` | Counter | `{message}` | Messages handed to the exporter |
| `titan.message.dropped` | Counter | `{message}` | Messages a dispatch handler stopped or failed on |
| `titan.delivery.attempted` | Counter | `{message}` | Messages handed to subscribers, one per subscriber |
| `titan.export.failed` | Counter | `{export}` | Exports that timed out or failed, by `reason` |
| `titan.stomp.error.sent` | Counter | `{frame}` | STOMP `ERROR` frames sent, by `reason` |
| `titan.eventloop.count` | UpDownCounter | `{loop}` | Running event loops, by `type` |
| `titan.eventloop.pending.tasks.max` | Gauge | `{task}` | Tasks waiting in the longest event loop queue, by `type` |
| `titan.eventloop.busy.time` | Counter | `ns` | Time event loops spent running tasks and I/O instead of waiting, by `type` |

A connection counts once its TCP, TLS, or WebSocket handshake finishes, and
becomes a session once Titan sends CONNECTED. The difference between
`titan.connection.count` and `titan.session.count` is the number of connections
still waiting to CONNECT. A client that drops without DISCONNECT stays counted
for up to about a second, until Titan's inactive-connection cleanup runs.

`titan.message.refused` carries a `reason` attribute: `full`, `paused`,
`too_large`, and `closed` come from the destination queue, and `flow_control`
means heap pressure refused the message. `titan.export.failed` carries
`timeout` when an export took longer than five seconds and `error` when it
failed. Messages that reached subscribers are `titan.delivery.attempted` minus
`titan.delivery.skipped`.

`titan.stomp.error.sent` carries the name of the
[STOMP error code](../reference/error-codes.md) in `reason`, in lower case:
`too_many_subscriptions` for `3001`, `invalid_frame` for `2101`, and so on. An
`ERROR` without a Titan code, sent by a handler you installed, counts as `other`.
Queue refusals appear both here and in `titan.message.refused`.

The event loop metrics carry a `type` attribute: `primary` loops accept
connections, `secondary` loops read and write them, and `task` loops run work
kept off the I/O loops. Loops of one type are reported together.
`titan.eventloop.pending.tasks.max` is the queue length of the loop that is
furthest behind. A value that keeps growing means a secondary loop cannot keep
up with the writes handed to it, or is stuck inside one task.

`titan.eventloop.busy.time` adds up the time loops spend outside the selector
wait. Its rate divided by `titan.eventloop.count` is the average utilization of
that loop type, between 0 and 1. A loop adds its time once a millisecond of
work has gathered and only between tasks, so a loop stuck inside one task does
not move this value until the task returns;
`titan.eventloop.pending.tasks.max` shows that case.

Metric names may change before Titan 1.0.

## Not exported

- Traces and logs. Titan does not create spans or forward `traceparent`.
- JVM metrics such as heap, threads, and GC. The OpenTelemetry Java agent can
  provide them; running the agent does not change what Titan exports.

The OpenTelemetry SDK writes its own messages through `java.util.logging`, so
they appear on standard error rather than in Titan's log format.
