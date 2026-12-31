# Dispatch routing

Titan's fanout runtime routes messages by **exact destination identity**. A
destination is a validated path stored in `Destination`; it is not classified
as a queue or topic from its prefix.

```text
/orders
/orders/created
/events/notifications
```

All three are ordinary routing keys. `/queue/orders` and `/topic/orders` are
also valid strings, but `queue` and `topic` have no reserved meaning inside the
dispatcher.

A destination is one to eight segments, each a `/` followed by letters, digits,
`_`, `-`, or `.`, and at most 256 characters in all. Only `/` separates
segments: a dot is a character like any other. The limits keep the cost of
routing one message small. A `SEND` or `SUBSCRIBE` with any other destination is
answered with an `ERROR` frame and the connection is closed.

### Patterns

A segment of `*` or `**` makes the destination a pattern. `*` matches exactly
one segment, and `**` matches zero or more. Either may stand anywhere and more
than once, but always as a whole segment: `/orders/ord*` is not a destination.
A wildcard counts toward the eight segments, though `**` matches any number.

| Pattern | Matches | Does not match |
| --- | --- | --- |
| `/orders/*` | `/orders/a`, `/orders/b` | `/orders`, `/orders/a/x` |
| `/orders/**` | `/orders`, `/orders/a`, `/orders/a/x` | `/payments` |
| `/*` | `/orders`, `/payments` | `/orders/a` |
| `/**` | every destination of the group | |
| `/queue/**/ee` | `/queue/ee`, `/queue/a/ee`, `/queue/a/b/ee` | `/queue/a/ee/x` |

A `SUBSCRIBE` to a pattern gets the messages of every destination it matches, as
described in [How subscriptions match](#how-subscriptions-match). A `SEND` to a
pattern puts the message into the queue of every destination it matches, as
described in [Sending to a pattern](#sending-to-a-pattern). A queue always
belongs to one destination, never to a pattern.

## The publish path

When `titan-dispatch` is on the classpath, Titan replaces the STOMP server's
default `SEND` handler with `StompSendToFanoutHandler`. One inbound frame then follows this
path:

```mermaid
sequenceDiagram
    participant P as STOMP producer
    participant H as StompSendToFanoutHandler
    participant G as Gateway
    participant D as PathFinder
    participant Q as DispatcherQueue
    participant C as Destination consumer
    participant E as StompDispatchExporter

    P->>H: SEND destination=/orders
    H->>G: sparkDispatch(Message{/orders})
    G->>D: getOrPut(/orders)
    D->>C: start the consumer when the queue is created
    D-->>G: exact queue for /orders
    G->>Q: enqueue(message)
    C->>Q: dispatch with timeout
    Q-->>C: next FIFO message
    C->>E: export(/orders, payload)
    E->>E: find subscriptions that match /orders
```

The gateway's handler chain starts at the queue: `RouteDispatchChainHandler`
looks the queue up on the path finder and enqueues the message. The consumer is
not part of the chain. `FanoutDispatcher` starts it when the path finder creates
the queue and stops it when the queue is removed.

Custom handlers run after routing. This allows backup, validation, or metrics
work without putting protocol logic inside the queue.

The gateway runs its chain on the thread that calls it, which for a STOMP `SEND`
is the connection's event loop. Messages from one connection therefore enter
their queue in the order they were sent. A handler that blocks holds up every
connection on that event loop, so slow work belongs on a thread of its own.

`FanoutDispatcher` has a handler chain of its own, set with
`dispatcher.chainHandler(...)`. Every message the consumer takes from a queue
goes through it before the exporter is called. A message a handler does not
pass on, or fails on, is dropped: the queue completes it and it is not exported.

## How a queue is selected

`RouteDispatchChainHandler` does not search for the nearest path or every
matching prefix. It performs this operation:

```java
DispatcherQueue queue = pathFinder.getOrPut(message.getGroup(), message.getDestination());
queue.enqueue(message);
```

Consequently:

| Published destination | Selected dispatcher queue |
| --- | --- |
| `/orders` | `/orders` |
| `/orders/created` | `/orders/created` |
| `/orders/cancelled` | `/orders/cancelled` |

Even though these keys share a trie prefix, they are three independent queues.
Publishing to `/orders/created` never falls back to the `/orders` queue.

### Sending to a pattern

A `SEND` to `/orders/*` is one message to each destination the pattern matches in
the group of the `SEND`:

* every destination that has a queue;
* every destination that has a subscriber but no queue yet. Its queue is created,
  as it is for a `SEND` to that destination.

A subscription to a pattern does not add a destination, but it receives the
message of each destination it matches. With queues for `/orders/kr` and
`/orders/us`, a `SEND` to `/orders/*` gives a subscriber of `/orders/*` two
`MESSAGE` frames, one naming each destination.

Each queue accepts or refuses its message on its own. If at least one accepts, the
`SEND` succeeds, and a requested `RECEIPT` does not say that others refused. The
server logs those refusals and counts them in `titan.message.refused`. If every
queue refuses, the `SEND` is answered with the `ERROR` of one of them. If nothing
matches, the message is dropped and the `SEND` succeeds.

The number of destinations is not limited. The connection's event loop fills the
queues one after another, so a `SEND` to `/**` on a server with many destinations
holds up the other connections of that event loop.

## Queue creation and capacity

`getOrPut` atomically returns the existing queue or creates one for the exact
destination. A queue created by normal publishing uses
`DispatcherQueue.DEFAULT_CAPACITY`, currently `11` messages.

You can create the queue before traffic arrives and choose its capacity:

```bash
titan --addr http://localhost:7777 queue create /orders --max-pending-bytes 1048576
```

Queue creation is idempotent. If `/orders` already exists, a later create call
returns that queue and does not replace its original capacity.

The queue uses a FIFO `LinkedBlockingQueue` with a separate pending-byte limit
and is the handoff point between producers and the destination consumer:

* enqueue preserves insertion order;
* manual pause immediately refuses new enqueue attempts and suspends dispatch until resume;
* pressure pause refuses new messages while consumers drain the queue to the resume threshold;
* size and capacity are exposed through monitoring and JMX;
* non-empty deletion is rejected unless force deletion is requested;
* force deletion clears pending messages and stops the current consumer;
* publishing after deletion creates a new queue instance.

`enqueue` returns `DispatchResult`: `ACCEPTED`, `FULL`, `PAUSED`, `TOO_LARGE`, or
`CLOSED`. Refused messages do not wait for the queue to resume and do not proceed
to fanout. Acceptance means the message entered the queue, not that subscribers
received it. Titan does not provide durable retry or persistence for a refusal,
so capacity and queue pressure must be monitored.

On Titan's native STOMP transport, a confirmed queue refusal produces an `ERROR`
frame whose standard `message` header starts with one of these codes, such as
`1000 Queue full` (see [STOMP error codes](../reference/error-codes.md) for every
code):

| Code | Queue refusal |
| --- | --- |
| `1000` | Insufficient pending-byte capacity or pressure pause |
| `1001` | Manual pause |
| `1002` | Message exceeds the queue byte limit |
| `1003` | Queue is closed |

If the SEND requested a receipt, the ERROR includes the same ID in `receipt-id`.
The server closes the connection after the ERROR write completes or fails. A
rejected request does not receive a success RECEIPT. Other dispatch failures use
code `3201` instead of a queue refusal code; they do not establish whether the
message entered the queue.

The native Titan client uses `receipt-id` to fail the matching request future
with `DispatchRejectException` for a known queue refusal. Its `result()` exposes
the shared `DispatchResult`, and `result().code()` provides the numeric code.
Any other code, or none, remains a general STOMP failure. The original ERROR still reaches the application's
`errorHandler` after the request is settled.

Include a `receipt` header when the send future must reflect the server's
response. Without one, the future completes after the socket write and a later
refusal is reported through `errorHandler`. No failed message is automatically
resent.

## One consumer per destination

`FanoutDispatcher` keeps a concurrent map of queue to consumer task.
`computeIfAbsent` guarantees at most one active queue-draining task for each
queue. The same destination in two groups is two queues and two consumers.

The consumer takes up to `max-message-block-size` messages from its queue, one
by default, runs each through the dispatcher's handler chain, and hands the
ones that passed to the configured `DispatchExporter`. This preserves FIFO
processing within one destination while allowing different destination
consumers to progress independently on the dispatcher's virtual threads.

The `sparkDispatch()` future completes when the gateway's chain has run, which
is before the call returns. It does **not** mean that every remote subscriber has
received or acknowledged the message. See [Delivery guarantees](delivery-guarantees.md)
for the complete send, admission, fanout, and reconnect contract.

## How subscriptions match

After a message leaves the queue, `StompDispatchExporter` asks the server's
subscription registry for the subscriptions in the message's group whose
destination equals the message destination or is a [pattern](#patterns) that
matches it.

```text
Message destination       Subscription destination       Result
/orders                    /orders                        match
/orders/created            /orders                        no match
/orders                    /orders/*                      no match
/orders/created            /orders/*                      match
/orders                    /orders/**                     match
```

For every match, the exporter creates a separate STOMP `MESSAGE` frame
and copies the subscription id into its headers. This is the fanout step: one
message drained from one dispatcher queue can be written to multiple matching
subscriptions.

A pattern subscription also gets messages for destinations first used after it
subscribed. Each `MESSAGE` names the destination the message was sent to, not
the pattern. A connection with several subscriptions that match gets the message
once for each, with the same `message-id`. Messages to one destination arrive in
order; there is no order between the destinations a pattern matches.

If no subscription matches, the exporter has no recipients. The
message has already been removed from the in-memory queue; Titan does not retain
it for a future subscriber.

## Destination groups

A group is a namespace for destinations. `/orders` in group `market` and
`/orders` in group `notification` are two independent queues with independent
subscribers. Traffic that names no group belongs to the `default` group, which
always exists.

Producers and subscribers pick a group per frame with the `group` header:

```text
SEND
destination:/orders
group:market

{"id":42}^@
```

```text
SUBSCRIBE
destination:/orders
id:sub-1
group:market

^@
```

Rules:

- The header is optional on `SEND` and `SUBSCRIBE`. Without it the frame is in
  the `default` group. An empty value is treated the same as no header.
- A group is created the first time a `SEND` names it. Subscribing alone does
  not create a group or a queue, the same way subscribing does not create a
  destination queue.
- Names match `^[a-zA-Z0-9_-]{1,64}$`. A malformed name is answered with an
  `ERROR` frame and the connection is closed.
- `MESSAGE` frames carry `group` only when the message came from a group other
  than `default`. A client that never sends the header never receives it.
- Subscriptions match on group **and** destination, also when they name a pattern. A `market` subscriber
  of `/orders` never receives a `default` or `notification` message for
  `/orders`.
- An exporter that resolves its subscribers by destination alone cannot keep a
  group to itself. The raw TCP exporter therefore serves the `default` group
  only and refuses a message from any other, rather than handing it to every
  subscriber it knows.

The Java client and the Spring integration take the group as the first argument
of their send and subscribe methods. See
[the client example](../examples/client.md#destination-groups) and
[the Spring example](../examples/spring-client.md#destination-groups).

Queue management over HTTP and the CLI names the group alongside the
destination. See [the monitoring guide](../operate/monitoring.md#manage-queues)
for the `group` parameter and the `--group` flag.

### What a group costs

A group is a namespace, not a shared pool. Everything a destination owns exists
once per group:

- one `DispatcherQueue`, holding its own pending messages;
- one consumer task on the dispatcher's virtual threads;
- one JMX MBean, named for the group and the destination.

`max-pending-bytes` is that one queue's limit, not a server-wide budget. Ten
groups holding `/orders` at 64 MiB each admit 640 MiB of backlog between them.
The limit is a ceiling the queue refuses beyond, not memory reserved up front.

Groups are created on demand by whichever `SEND` names one first, and nothing
caps how many exist; only the 64-character name rule applies. Deleting the last
queue of a group does not delete the group, and a group with no queues appears
nowhere in monitoring output. What the CLI summarises as `N queues in N groups`
is the number of groups that currently hold a queue, not the number the
dispatcher knows about.

Where group names come from client input rather than from configuration, treat
the queue and consumer count as growing with them and watch `queue list`.

## Fanout mode versus the default STOMP handler

The dispatcher-queue path described above is installed whenever the
`titan-dispatch` module is on the classpath, as it is in the standalone server.
Without it, Titan's default STOMP `SEND` handler looks up the matching
subscriptions and writes to them directly; it does not pass the frame through
`Gateway` or a `DispatcherQueue`.

This distinction matters when embedding the STOMP server: installing
`StompSendToFanoutHandler` is what connects inbound `SEND` frames to Titan's
dispatcher routing pipeline.
