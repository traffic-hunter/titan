# Spring Client Example

Use `titan-spring-client` when a Spring Boot application needs to connect to a
running Titan STOMP server.

## Dependency

Gradle:

```kotlin
repositories {
    mavenCentral()
}
```

```kotlin
implementation("org.traffichunter.titan:titan-spring-client:0.9.2")
```

## Enable Titan

```java
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.traffichunter.titan.springframework.stomp.annotation.EnableTitan;

@EnableTitan
@SpringBootApplication
public class Application {

    static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

## Configure Connection

```yaml
spring:
  titan:
    auto-start: true
    auto-connect: true
    endpoint: ws://127.0.0.1:8080/stomp
    login: guest
    passcode: guest
    virtual-host: guest
    connect-timeout-millis: 30000
    heartbeat-x: 1000
    heartbeat-y: 1000
```

`spring.titan.endpoint` is the preferred connection setting. It accepts
`tcp://host:port`, `ws://host:port/path`, and `wss://host:port/path` and takes
precedence over the legacy host, port, transport, and WebSocket path properties.

## Send Messages

```java
import org.springframework.stereotype.Service;
import org.traffichunter.titan.springframework.stomp.core.TitanTemplate;

@Service
public class NotificationPublisher {

    private final TitanTemplate titanTemplate;

    public NotificationPublisher(TitanTemplate titanTemplate) {
        this.titanTemplate = titanTemplate;
    }
    
    public void publish(String payload) throws Exception {
        titanTemplate.send("/notifications", payload);
    }
}
```

## Send Messages Asynchronously

```java
import java.util.concurrent.CompletableFuture;
import org.springframework.stereotype.Service;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.springframework.stomp.core.TitanTemplate;

@Service
public class AsyncNotificationPublisher {

    private final TitanTemplate titanTemplate;

    public AsyncNotificationPublisher(TitanTemplate titanTemplate) {
        this.titanTemplate = titanTemplate;
    }

    public CompletableFuture<StompFrames> publish(String payload) {
        return titanTemplate.sendAsync("/notifications", payload);
    }
}
```

## Receive Messages

```java
import org.springframework.stereotype.Component;
import org.traffichunter.titan.springframework.stomp.annotation.TitanListener;

@Component
public class NotificationListener {

    @TitanListener(destination = "/notifications")
    public void onMessage(String payload) {
        System.out.println(payload);
    }
}
```

A payload is a `String` (sent as UTF-8), a `byte[]`, or the remaining bytes of
a `ByteBuffer`. `send` waits for the result and `sendAsync` returns it as a
`CompletableFuture`; both take the same payload types, headers, and destination
group. `TitanTemplate` copies the payload before the call returns, so the
caller may reuse it, and a `ByteBuffer` keeps its position. `send` waits up to
`spring.titan.connect-timeout-millis`. Use `@TitanListener` for annotation-driven
message handling.

## Send Objects

`convertAndSend` and `convertAndSendAsync` take any object and write it with the
same message converters `@TitanListener` uses to read payloads:

```java
public record Order(long id, String item) { }

titanTemplate.convertAndSend("/orders", new Order(42, "book"));
titanTemplate.convertAndSendAsync("market", "/orders", new Order(42, "book"));
```

A `String`, `byte[]`, or `ByteBuffer` is written as the same bytes `send` sends.
Other objects become JSON through Spring's Jackson message converter, and a
listener method can take the same type back. The converter's content type, such
as `application/json`, goes in the `content-type` header unless the headers you
pass already set one. Subscribers get the same `content-type` on the MESSAGE
frame, whether they use Titan or another STOMP client. To send headers without a
group, pass the `default` group:

```java
titanTemplate.convertAndSend("default", "/orders", order, Map.of(Elements.RECEIPT, "r-1"));
```

Which Jackson writes the JSON depends on the Spring version:

| Application | JSON converter |
| --- | --- |
| Spring Boot 4 / Spring 7 | Jackson 3, which the Titan client already depends on |
| Spring Boot 3 / Spring 6 | Jackson 2 from the application, usually through `spring-boot-starter-json` or `spring-boot-starter-web` |

A Spring Boot 3 application without Jackson 2 can still send and receive
`String`, `byte[]`, and `ByteBuffer` payloads. An object then fails with
`MessageConversionException` before anything is sent, or before the listener
method runs.

`TitanTemplate` and `@TitanListener` both use the `titanMessageConverter` bean.
Titan registers a default one unless the application defines a bean with that
name, for example to use the application's own Jackson settings:

```java
@Bean
SmartMessageConverter titanMessageConverter(ObjectMapper objectMapper) {
    return new CompositeMessageConverter(List.of(
            new StompFrameMessageConverter(),
            new ByteArrayMessageConverter(),
            new StringMessageConverter(),
            new MappingJackson2MessageConverter(objectMapper)));
}
```

Keep `StompFrameMessageConverter` in the list if a listener method takes
`StompFrames`. On Spring 7 with Jackson 3, use `JacksonJsonMessageConverter`
with the application's `JsonMapper` instead.

## Destination Groups

`@TitanListener` subscribes within a destination group and `TitanTemplate`
publishes to one. A blank group means `default`. The wire rules are in
[Destination groups](../concepts/destinations.md#destination-groups).

```java
import org.springframework.stereotype.Component;
import org.traffichunter.titan.springframework.stomp.annotation.TitanListener;

@Component
public class OrderListeners {

    @TitanListener(group = "market", destination = "/orders")
    public void onMarketOrder(String payload) {
    }

    @TitanListener(group = "notification", destination = "/orders")
    public void onNotificationOrder(String payload) {
    }
}
```

The group accepts a property reference, which is resolved against the Spring
environment:

```java
@TitanListener(group = "${titan.order-group}", destination = "/orders")
public void onOrder(String payload) {
}
```

A placeholder nothing resolves, or a name outside `^[a-zA-Z0-9_-]{1,64}$`, fails
while listeners are being discovered rather than at the first SUBSCRIBE.

Publishing and programmatic subscribing name the group first:

```java
template.send("market", "/orders", "{\"id\":42}");
template.send("market", "/orders", payload);
template.subscribe("market", "/orders", frame -> handle(frame));
```

Each listener keeps the subscription identifier the client assigned it, so
stopping one listener leaves the other listeners on the same destination running.
Stopping a listener while the connection is down drops its subscription too, so a
later reconnect does not bring it back.

## Lifecycle And Acknowledgement

When `auto-start` is enabled, the Spring context starts the configured client.
When `auto-connect` is enabled, the manager connects during startup. If a caller
uses `TitanTemplate` or a listener before a connection exists, the manager starts
and connects the client before resolving operations.

`@TitanListener` acknowledges `MESSAGE` frames after the listener method returns
successfully. If listener invocation fails, the configured error handler is
called and the frame is negatively acknowledged when a `message-id` header is
available.
When the endpoint property is absent,
`spring.titan.transport=websocket` upgrades the selected client connection at
`spring.titan.websocket-path`. The host and port then come from
`spring.titan.host` and `spring.titan.port`.

## TLS With PKCS12

Secure WebSocket connections use a named Spring SSL bundle. Titan receives the
key and trust managers prepared by Spring, so certificate locations and passwords
remain in Spring Boot's standard SSL configuration.

```yaml
spring:
  titan:
    endpoint: wss://localhost:8443/stomp
    ssl:
      bundle: titan-client
      verify-hostname: true
  ssl:
    bundle:
      jks:
        titan-client:
          truststore:
            location: classpath:titan-client.p12
            password: secret
            type: PKCS12
```

Providing the bundle for a TCP endpoint enables TLS directly over that TCP
connection.
