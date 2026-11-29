<p align="center">
  <img src=".github/assets/titan-flow-lockup.svg" alt="Titan" width="420">
</p>

# Titan

[![Release](https://img.shields.io/github/v/release/traffic-hunter/titan)](https://github.com/traffic-hunter/titan/releases)
[![Maven Central](https://img.shields.io/maven-central/v/org.traffichunter.titan/titan-stomp)](https://central.sonatype.com/artifact/org.traffichunter.titan/titan-stomp)
[![CI](https://github.com/traffic-hunter/titan/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/traffic-hunter/titan/actions/workflows/ci.yml)

Titan is a lightweight message dispatch platform for real-time STOMP messaging
over TCP, WebSocket, and TLS. It provides an in-memory destination queue,
fanout delivery, reconnecting Java clients, Spring Boot integration, and local
runtime monitoring in a standalone JVM process. Titan uses an at-most-once
delivery attempt model: each accepted message gets one live delivery attempt
per matching subscription, without durable retry or replay.

Use Titan for notifications, chat-style messaging, telemetry fanout, and live
interaction backends where messages can be handled in memory. Titan is not an
in-process event bus or a durable broker replacement.

> **Pre-release:** Titan `0.x.x` versions are pre-releases. Public APIs,
> configuration keys, and runtime behavior may change between any `0.x`
> versions without a compatibility guarantee. The stable compatibility contract
> starts with `1.0.0`.

## Why Titan?

- **STOMP without a large broker stack.** Run a standalone JAR and connect using
  TCP or WebSocket.
- **One client API.** `TitanClient` provides the messaging contract while
  Titan's native transport handles TCP, WebSocket, and TLS connections.
- **Connection recovery.** The client reconnects after an unexpected disconnect
  and restores active subscriptions.
- **Spring-native usage.** Send with `TitanTemplate` and receive with
  `@TitanListener`.
- **Built-in visibility.** Inspect JVM and destination queue state through the
  local monitor API or terminal CLI.

Choose Titan when lightweight, in-memory STOMP dispatch is the goal. Choose a
durable broker such as Kafka or RabbitMQ when persistence, replicated logs,
clustering, or guaranteed recovery across server restarts is required.

## Quick Start

### 1. Download the server

Titan requires JDK 21 or newer. Download the standalone JAR from
[GitHub Releases](https://github.com/traffic-hunter/titan/releases), or use:

```bash
curl -LO https://github.com/traffic-hunter/titan/releases/download/0.9.2/titan-server-0.9.2.jar
```

### 2. Create `titan-env.yml`

```yaml
titan:
  monitor:
    enabled: true
    host: 127.0.0.1
    port: 7777
  servers:
    - name: stomp-dispatch
      protocol: stomp
      host: 0.0.0.0
      port: 61613
      protocol-options:
        supported-versions: "1.2"
        fanout-mode: "virtual"
```

### 3. Start Titan

```bash
java -Dtitan.environment.path=./titan-env.yml \
  -jar titan-server-0.9.2.jar
```

The STOMP server now listens on `localhost:61613`. Verify the node through the
monitor endpoint:

```bash
curl http://localhost:7777/titan/monitor/health
curl http://localhost:7777/titan/monitor/snapshot
```

Alternatively, start the standalone server with Docker Compose:

```bash
docker compose up --build
```

The Compose configuration exposes STOMP on `61613` and binds the monitor API
to `127.0.0.1:7777`. Edit `docker/titan-env.yml` to change the server transport
or runtime settings.

Open the terminal dashboard in a second terminal:

```bash
docker compose --profile tools run --rm titan-cli
```

Continue with the [Java client](./docs/examples/client.md) or
[Spring Boot client](./docs/examples/spring-client.md) to subscribe and send a
message. The complete walkthrough is available in the
[Quickstart guide](./docs/quickstart.md).

## Installation

Titan artifacts are published to Maven Central.

Released container images are available from GitHub Container Registry:

```bash
docker pull ghcr.io/traffic-hunter/titan:latest
docker run --rm --name titan \
  -p 61613:61613 \
  -p 127.0.0.1:7777:7777 \
  ghcr.io/traffic-hunter/titan:latest
```

The image includes a container-ready default configuration. Override it when
you need custom server or monitor settings:

```bash
docker run --rm --name titan \
  -p 61613:61613 \
  -p 127.0.0.1:7777:7777 \
  -v "$PWD/titan-env.yml:/etc/titan/titan-env.yml:ro" \
  ghcr.io/traffic-hunter/titan:latest
```

The mounted configuration must bind Titan servers and the monitor endpoint to
`0.0.0.0` so Docker can publish their ports. Pin a release tag instead of
`latest` for production deployments.

The terminal monitor is published as a separate image. Run both images on one
Docker network when using the CLI without Compose:

```bash
docker network create titan
docker run --detach --name titan --network titan \
  -p 61613:61613 -p 127.0.0.1:7777:7777 \
  ghcr.io/traffic-hunter/titan:latest
docker run --rm -it --network titan \
  ghcr.io/traffic-hunter/titan-cli:latest \
  --addr http://titan:7777
```

```kotlin
repositories {
    mavenCentral()
}
```

For a Spring Boot application:

```kotlin
implementation("org.traffichunter.titan:titan-spring-client:0.9.2")
```

For a standalone Java client:

```kotlin
implementation("org.traffichunter.titan:titan-client:0.9.2")
```

Low-level server and extension artifacts:

| Artifact | Purpose |
| --- | --- |
| `titan-stomp` | STOMP server and low-level transport APIs |
| `titan-dispatch` | Destination routing and fanout delivery |
| `titan-monitor` | Local HTTP monitoring server |
| `titan-monitor-otel` | OTLP metrics export |
| `titan-bootstrap` | Standalone runtime bootstrap |
| `titan-core` | Core transport and runtime primitives |

These artifacts make up the standalone runtime. Apart from
`TitanBootstrap.run(String)`, their Java APIs are used only when embedding a
server and are not covered by compatibility guarantees.

Use the same `0.9.2` version for each artifact. `TitanClient` uses Titan's
native event-loop and channel implementation.

## Basic Commands

```bash
# Start the standalone server
java -Dtitan.environment.path=./titan-env.yml -jar titan-server-0.9.2.jar

# Check health and inspect a snapshot
curl http://localhost:7777/titan/monitor/health
curl http://localhost:7777/titan/monitor/snapshot

# Build and test from source
./gradlew build
./gradlew test

# Build the standalone server JAR from source
./gradlew :bootstrap:shadowJar
```

Prebuilt releases also contain the terminal monitor CLI:

```bash
tar -xzf titan-cli-0.9.2-linux-amd64.tar.gz
./titan --addr http://localhost:7777
./titan --addr http://localhost:7777 --view queues
./titan --addr http://localhost:7777 queue list
```

The same CLI is available as `ghcr.io/traffic-hunter/titan-cli` for Linux
`amd64` and `arm64` containers.

See [Monitoring and CLI](./docs/operate/monitoring.md) for queue management,
authentication, and platform-specific archives.

## Documentation

- [Quickstart](./docs/quickstart.md)
- [How Titan works](./docs/concepts/how-titan-works.md)
- [Delivery guarantees](./docs/concepts/delivery-guarantees.md)
- [Java client](./docs/examples/client.md)
- [Spring Boot client](./docs/examples/spring-client.md)
- [Server embedding](./docs/examples/server.md)
- [Configuration, WebSocket, and TLS](./docs/reference/configuration.md)
- [Monitoring and CLI](./docs/operate/monitoring.md)
- [OpenTelemetry metrics](./docs/operate/opentelemetry.md)

## Support

- Report bugs and request features through
  [GitHub Issues](https://github.com/traffic-hunter/titan/issues).
- Use an issue to discuss a proposed contribution before starting a large
  change.
- Check existing issues and documentation before opening a new report. Include
  the Titan version, JDK version, transport, configuration, and relevant logs
  when reporting a runtime problem.

## Project Scope

- STOMP over TCP and WebSocket is the primary protocol surface.
- Dispatch and fanout state is currently held in memory.
- Monitoring focuses on local JVM, channel, and destination queue visibility.
- Durable storage, clustering, and replicated delivery are not current runtime
  guarantees.
- Delivery uses an at-most-once attempt model. A SEND receipt confirms queue
  admission, not subscriber processing. See [Delivery guarantees](./docs/concepts/delivery-guarantees.md).

## Development

Requirements:

- JDK 21+
- Gradle wrapper (`./gradlew`)
- Go 1.22+ for `titan-cli`

`./gradlew build` also runs the smoke suites. `smoke-titan` starts the packaged
server JAR and connects over TCP, WebSocket, TLS, and WSS. `smoke-spring` runs
the Spring client against a server started in the same JVM. To run one suite on
its own:

```bash
./gradlew :smoke-test:smoke-spring:test
./gradlew :smoke-test:smoke-titan:test
```

Project policies and direction:

- [Contributing](CONTRIBUTING.md)
- [Roadmap](ROADMAP.md)
- [Maintainers](MAINTAINERS.md)
- [Security Policy](SECURITY.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)

## Contributors

Thanks to everyone who has contributed to Titan.

<a href="https://github.com/traffic-hunter/titan/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=traffic-hunter/titan" alt="Titan contributors"/>
</a>

See the full [GitHub contributors list](https://github.com/traffic-hunter/titan/graphs/contributors).

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE).
