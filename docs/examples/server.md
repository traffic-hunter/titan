# Server Example

Titan servers can be started from `titan-env.yml` through `TitanBootstrap`, or
embedded directly through the STOMP server API. Only the first is a stable API.

## Bootstrap From Configuration

Use this path for normal application startup.

### Dependencies

Gradle:

```kotlin
repositories {
    mavenCentral()
}
```

```kotlin
implementation("org.traffichunter.titan:titan-bootstrap:0.9.2")
implementation("org.traffichunter.titan:titan-core:0.9.2")
implementation("org.traffichunter.titan:titan-stomp:0.9.2")
implementation("org.traffichunter.titan:titan-dispatch:0.9.2")
implementation("org.traffichunter.titan:titan-monitor:0.9.2")
```

`titan-bootstrap` does not bring the other modules with it. Titan finds them on the
classpath at startup and runs without the ones that are missing, so list every module the
server needs: `titan-dispatch` for destination queues and flow control, `titan-monitor` for
the monitoring endpoint.

### `titan-env.yml`

```yaml
titan:
  host: 0.0.0.0
  port: 61613
  tcp:
    options:
      tcp-no-delay: true
    stomp:
      max-frame-length: 1048576
      heartbeat-send-millis: 1000
      heartbeat-receive-millis: 1000
```

For STOMP over WebSocket, replace the `tcp` block with a `websocket` block and
add an upgrade path:

```yaml
titan:
  host: 0.0.0.0
  port: 8080
  websocket:
    path: /stomp
    options:
      tcp-no-delay: true
    stomp:
      max-frame-length: 1048576
```

The path is optional and defaults to `/`. A leading slash is also optional for
an explicitly configured path.

See [Configuration](../reference/configuration.md) for TLS key-store settings.
Custom WebSocket clients must request the `v12.stomp` subprotocol.

### Start

```java
import org.traffichunter.titan.bootstrap.TitanBootstrap;

public class TitanServerApplication {

    public static void main(String[] args) {
        TitanBootstrap.run("./titan-env.yml");
    }
}
```

## Embed A STOMP Server

Use this path for tests, experiments, or applications that need direct control
over the server instance.

> The embedding API is not part of Titan's stable API. `StompServer`,
> `EventLoopGroups`, `Gateway`, `FanoutDispatcher`, and the STOMP handlers can change in any
> release. Use the bootstrap path above for production servers.

```java
import java.util.concurrent.TimeUnit;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.transport.stomp.StompServer;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.dispatch.Dispatcher;
import org.traffichunter.titan.dispatch.FanoutDispatcher;
import org.traffichunter.titan.dispatch.Gateway;
import org.traffichunter.titan.dispatch.PathFinder;
import org.traffichunter.titan.dispatch.StompSendToFanoutHandler;
import org.traffichunter.titan.dispatch.exporter.StompDispatchExporter;

public class EmbeddedStompServerExample {

    public static void main(String[] args) throws Exception {
        EventLoopGroups groups = EventLoopGroups.group(1, 4);
        StompServer server = StompServer.open(
                groups,
                StompServerOption.builder()
                        .heartbeatX(1000L)
                        .heartbeatY(1000L)
                        .build()
        );

        PathFinder pathFinder = PathFinder.getDefault();
        Gateway gateway = Gateway.of(pathFinder);
        Dispatcher dispatcher = new FanoutDispatcher(
                new StompDispatchExporter(server.connection()),
                pathFinder
        );

        try {
            server
                    .onStomp(handler -> handler
                            .sendHandler(new StompSendToFanoutHandler(gateway)))
                    .start()
                    .listen("0.0.0.0", 61613)
                    .get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            gateway.close();
            dispatcher.close();
            if (server.isStart()) {
                server.shutdown(30, TimeUnit.SECONDS);
            }
            throw e;
        }
    }
}
```

`StompServer.open(...).onStomp(...).onChannel(...).start()` configures the
embedded server fluently. `listen(...)` returns a promise so callers can wait
until the bind operation completes.

### Start Asynchronously

`listen(...)` returns a Titan promise. Keep the promise asynchronous when the
application wants to react to bind completion without blocking the caller.

```java
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.transport.stomp.StompServer;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;

public class AsyncEmbeddedStompServerExample {

    public static void main(String[] args) {
        EventLoopGroups groups = EventLoopGroups.group(1, 4);
        StompServer server = StompServer.open(groups, StompServerOption.builder().build())
                .onStomp(handler -> handler);

        server.start()
                .listen("0.0.0.0", 61613)
                .addListener(result -> {
                    if (result.isSuccess()) {
                        System.out.println("Titan STOMP server is listening");
                        return;
                    }

                    result.error().printStackTrace();
                    server.shutdown();
                });
    }
}
```

For long-running applications, keep the process alive and shut the server down
from the application's lifecycle hook.
