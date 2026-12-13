# Modules

Titan is published as focused Maven artifacts so applications can depend on the
runtime layers they actually use.

| Artifact | Responsibility |
| --- | --- |
| `titan-bootstrap` | Environment loading and runtime startup |
| `titan-core` | Event loops, channels, TCP/WebSocket/TLS transport, and concurrency primitives |
| `titan-stomp` | STOMP codec, TCP/WebSocket server, and low-level client drivers |
| `titan-client` | `TitanClient` facade for Titan's native client |
| `titan-dispatch` | Routing, queue management, and one-to-many dispatch gateways and exporters |
| `titan-monitor` | JVM and dispatcher monitoring snapshots, HTTP endpoints, and the Prometheus scrape endpoint |
| `titan-monitor-otel` | OTLP export of the monitor's metrics |
| `titan-spring-client` | Spring Boot auto-configuration, `TitanTemplate`, and `@TitanListener` |

## Maven coordinates

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("org.traffichunter.titan:titan-client:0.9.2")
}
```

Applications should normally depend on `titan-client` or
`titan-spring-client`. Use `titan-stomp` when embedding a server or working with
the low-level protocol surface; that API is not stable and can change in any
release. The standalone distribution combines bootstrap, core, STOMP, dispatch,
monitoring, and OpenTelemetry export modules.
