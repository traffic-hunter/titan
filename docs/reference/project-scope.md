# Project scope

Titan's production focus is real-time STOMP dispatch over TCP and WebSocket.

## In scope

* STOMP server and client connections
* TCP and WebSocket server and client transport
* TLS-protected transport
* Exact destination routing through per-destination FIFO dispatcher queues, with
  `*` and `**` patterns in `SEND` and `SUBSCRIBE`
* In-memory fanout delivery
* Native Java and Spring Boot clients
* Local JVM, connection, server, and dispatcher visibility

## Not a current promise

Titan does not currently promise:

* Durable message storage across node restarts
* Historical replay or long-term retention
* A drop-in replacement for a mature message broker
* Fully evolved retry, nack, and listener error policies in every client path
* Multi-node consensus or replicated queue state
* A stable Java API for embedding the server or extending dispatch

These boundaries are intentional documentation, not hidden caveats. Evaluate
delivery and recovery requirements before placing Titan on a critical message
path. The current runtime contract is described in
[Delivery guarantees](../concepts/delivery-guarantees.md).

## Compatibility baseline

* JDK 21 or newer
* STOMP 1.2 as the primary configured protocol version
* Go 1.22 or newer when building `titan-cli` from source

For project development and test commands, see the repository's root README and
[Contributing](../guide/CONTRIBUTING.md).
