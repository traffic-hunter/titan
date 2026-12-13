# Configuration

Titan reads its standalone runtime configuration from `titan-env.yml`. Pass the
path with the `titan.environment.path` system property.

```bash
java -Dtitan.environment.path=./titan-env.yml -jar titan-server-0.9.2.jar
```

A process runs one STOMP server. Choose its transport by writing exactly one of
the `tcp` and `websocket` blocks; Titan stops at startup when both or neither
are present.

```yaml
titan:
  host: 0.0.0.0
  port: 61613
  worker: 0

  tcp:
    options:
      tcp-no-delay: true
    tls:
      path: /etc/titan/server.p12
    stomp:
      max-frame-length: 1048576
```

Values need no quotes: `65536`, `true`, and `0.90` are read as numbers and
booleans. Titan stops at startup when a key is unknown, sits in the wrong block,
or holds a value of the wrong type. Every key except `port` is optional.

## Server

| Key | Purpose | Default |
| --- | --- | --- |
| `host` | Bind address | `0.0.0.0` |
| `port` | Bind port, 1 to 65535 | Required |
| `worker` | Threads that read and write connections and handle STOMP frames; `0` uses twice the CPU cores | `0` |
| `tcp` | Serve STOMP over TCP | |
| `websocket` | Serve STOMP over WebSocket | |

The `tcp` and `websocket` blocks hold the same `options`, `tls`, and `stomp`
blocks. Only `websocket` adds `path`.

A block written with nothing under it, such as `tcp:`, uses every default.

## Socket options

`options` sets TCP socket options. They apply to `websocket` as well, since
WebSocket runs over TCP.

| Key | Purpose | Default |
| --- | --- | --- |
| `reuse-address` | Allow the listening socket to bind an address in `TIME_WAIT` | `true` |
| `tcp-no-delay` | Disable Nagle's algorithm on connections | `true` |
| `keep-alive` | Send TCP keep-alive probes on idle connections | `false` |
| `send-buffer-size` | Socket send buffer in bytes | Operating system default |
| `receive-buffer-size` | Socket receive buffer in bytes | Operating system default |

## STOMP

| Key | Purpose | Default |
| --- | --- | --- |
| `max-frame-length` | Maximum STOMP frame size in bytes | `1048576` |
| `heartbeat-send-millis` | Interval at which the server sends heartbeats; `0` disables it | `1000` |
| `heartbeat-receive-millis` | Interval at which the server expects client heartbeats; `0` disables it | `1000` |
| `connect-timeout-millis` | Time an accepted connection has to finish the TLS handshake and WebSocket upgrade, and then again to send `CONNECT`, before it is closed; `0` disables it | `10000` |
| `max-subscriptions-by-client` | Most subscriptions one connection may hold; a `SUBSCRIBE` past it gets an `ERROR` frame and the connection is closed | `1000` |
| `max-message-block-size` | Most messages a destination consumer takes from its queue and hands to subscribers at once, from 1 to 64; `1` delivers one message at a time | `1` |
| `max-message-block-bytes` | Body bytes after which the consumer stops adding messages to a block, from 1 to 32768 | `16384` |

Titan accepts STOMP 1.2 only.

Frames may carry headers Titan does not use, such as `persistent` from other
STOMP clients. Titan ignores them and does not pass them on to subscribers. When
a header repeats, the first value counts. A frame Titan cannot parse, including
one with an unknown command, is answered with `2101 Invalid frame` (see
[STOMP error codes](error-codes.md)).

A block only forms from messages already waiting in the destination queue, so a
larger `max-message-block-size` changes nothing while the queue stays empty.
Under a backlog it raises throughput, and a subscriber whose connection cannot
take a write then misses the whole block instead of one message.

## Authentication

Writing an `auth` block under `stomp` makes the server check the `login` and
`passcode` headers of every `CONNECT` against the listed users. Without the
block, any client that reaches the port can connect.

```yaml
titan:
  port: 61613
  tcp:
    stomp:
      auth:
        users:
          - login: app
            passcode: app-secret
          - login: worker
            passcode: worker-secret
```

| Key | Purpose | Default |
| --- | --- | --- |
| `users` | Users allowed to connect, each with a `login` and a `passcode` | Required |

Titan stops at startup when `users` is empty, a `login` or `passcode` is blank,
or a `login` appears twice. A `CONNECT` with a missing or wrong `login` or
`passcode` is answered with `2004 Authentication failed` (see
[STOMP error codes](error-codes.md)), and the answer does not say which of the
two was wrong. A user who connects may send to and subscribe to every
destination.

Passcodes are stored as written, so keep `titan-env.yml` readable only by the
Titan process, and turn on TLS so they do not cross the network in the clear.
Titan clients send them with `StompSessionOption.login` and `passcode`; Spring
clients with `spring.titan.login` and `spring.titan.passcode`.

## WebSocket

Use the `websocket` block to carry STOMP frames through an HTTP upgrade. The
configured port accepts WebSocket connections at `path`.

```yaml
titan:
  host: 0.0.0.0
  port: 8080
  websocket:
    path: /stomp
```

Titan clients use the same STOMP behavior after the WebSocket upgrade. Spring
clients can connect with
`spring.titan.endpoint=ws://localhost:8080/stomp`.
Custom WebSocket clients must negotiate the `v12.stomp` subprotocol.
When `path` is omitted or blank, Titan uses `/`. A configured path may be
written as either `stomp` or `/stomp`; Titan normalizes both to `/stomp` before
the HTTP upgrade.

## TLS

Writing a `tls` block turns TLS on. The key store must be readable by the Titan
process.

```yaml
titan:
  host: 0.0.0.0
  port: 61614
  tcp:
    tls:
      path: /etc/titan/server.p12
      type: PKCS12
      store-password: store-secret
      key-password: key-secret
      client-auth: none
```

| Key | Purpose | Default |
| --- | --- | --- |
| `path` | PKCS12 or JKS key-store path | Required |
| `type` | Key-store format: `PKCS12` or `JKS` | `PKCS12` |
| `store-password` | Password used to open the key store | Empty |
| `key-password` | Password used to access the private key | Empty |
| `client-auth` | Client certificate policy: `none`, `want`, or `need` | `none` |

## Flow control

```yaml
titan:
  flow-control:
    queue:
      enabled: true
      max-pending-bytes: 67108864
      resume-pending-bytes: 50331648
    heap:
      enabled: true
      high-watermark: 0.90
      low-watermark: 0.70
```

`queue` and `heap` are turned on separately, and both are off by default.
While `queue` is off, destination queues have no byte limit. While `heap` is
off, heap pressure is not checked.

| Key | Purpose | Default |
| --- | --- | --- |
| `queue.enabled` | Limit the bytes each destination queue may hold | `false` |
| `queue.max-pending-bytes` | Bytes a destination queue may hold before it stops admitting messages | `67108864` |
| `queue.resume-pending-bytes` | Bytes the queue must drain below before it admits again | `50331648` |
| `heap.enabled` | Refuse new messages under heap pressure | `false` |
| `heap.high-watermark` | Heap usage ratio at which new messages are refused | `0.90` |
| `heap.low-watermark` | Heap usage ratio below which messages are admitted again | `0.70` |

## Monitor

| Key | Purpose | Default |
| --- | --- | --- |
| `enabled` | Start the monitoring service | `false` |
| `host` | Monitor bind address | `127.0.0.1` |
| `port` | Monitor HTTP port | `7777` |
| `token` | Access token; empty means no authentication | Empty |
| `thread-pool-size` | Threads that serve monitor requests | `8` |
| `otel.enabled` | Export metrics over OTLP, independently of `enabled` | `false` |
| `tls` | Serve the monitor over HTTPS; same keys as [TLS](#tls) | Off |

See [Monitoring and CLI](../operate/monitoring.md) for endpoint and client
examples, [OpenTelemetry metrics](../operate/opentelemetry.md) for exporter
settings, and [Prometheus metrics](../operate/prometheus.md) for the scrape
endpoint.
