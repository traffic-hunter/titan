# Prometheus metrics

Prometheus can scrape Titan directly from the HTTP monitor. The endpoint serves
the same metrics that Titan exports over [OTLP](opentelemetry.md), with the same
names, so dashboards work whether Prometheus scrapes Titan, receives OTLP, or
reads from an OpenTelemetry collector.

## Enable the endpoint

The endpoint is part of the HTTP monitor and has no switch of its own:

```yaml
titan:
  monitor:
    enabled: true
    host: 0.0.0.0
    port: 7777
    token: change-me
    tls:
      path: /etc/titan/monitor.p12
      store-password: store-secret
      key-password: key-secret
```

The monitor binds to `127.0.0.1` by default. To let a Prometheus server on
another host scrape it, bind it to an address that host can reach, set a token,
and turn on [TLS](monitoring.md#enable-the-monitor) so the token is not sent in
plain text.

```bash
curl --cacert titan-ca.pem -H 'Authorization: Bearer change-me' https://localhost:7777/titan/monitor/metrics
```

The response uses the Prometheus text format, version 0.0.4, with
`Content-Type: text/plain; version=0.0.4; charset=utf-8`.

Titan's smoke tests check that Prometheus 3.17 scrapes this endpoint. Earlier
versions have not been tested.

## Scrape configuration

```yaml
scrape_configs:
  - job_name: titan
    metrics_path: /titan/monitor/metrics
    scheme: https
    tls_config:
      ca_file: /etc/prometheus/titan-ca.pem
    authorization:
      credentials_file: /etc/prometheus/titan-monitor-token
    static_configs:
      - targets: ["titan-1:7777"]
```

Leave out `scheme` and `tls_config` if the monitor serves plain HTTP, and
`authorization` if it has no token. `ca_file` is needed when the monitor's
certificate is not signed by a CA the Prometheus host already trusts.

Each scrape reads the same values as one `/monitor/snapshot` request. If reading
them fails, the endpoint answers 500 and the scrape shows as `up == 0`.

## Names

Titan's metric names are turned into Prometheus names the way OpenTelemetry
turns OTLP metrics into Prometheus metrics:

- Dots become underscores.
- A unit in braces, such as `{message}`, is dropped. `By` adds `_bytes` and
  `ns` adds `_nanoseconds`, unless the name already ends with it.
- Counters end in `_total`. Up-down counters and gauges become Prometheus
  gauges.
- Attributes such as `reason` and `type` become labels.

| Titan metric | Prometheus metric |
| --- | --- |
| `titan.message.received` | `titan_message_received_total` |
| `titan.message.refused` | `titan_message_refused_total{reason="full"}` |
| `titan.connection.count` | `titan_connection_count` |
| `titan.channel.write.pending.bytes` | `titan_channel_write_pending_bytes` |

See the [metric list](opentelemetry.md#metrics) for every metric and its
attributes. The endpoint does not add `target_info` or `otel_scope_name`;
Prometheus adds `job` and `instance` to each series itself.

Metric names may change before Titan 1.0.
