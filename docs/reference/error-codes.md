# STOMP error codes

STOMP has no status codes of its own: an `ERROR` frame carries a short `message`
header and a free-form body. Titan starts the `message` header of every `ERROR` it
sends with a numeric code, so any STOMP client shows the code, and a client can
tell the causes apart without reading the text. No header outside the STOMP 1.2
standard is used.

```text
ERROR
message:3001 Too many subscriptions
receipt-id:subscribe-7
content-type:text/plain
content-length:44

A client can hold at most 1000 subscriptions
```

- `message` is the code, a space, and the fixed text of that code. Read the code
  as the digits before the first space.
- The body says what went wrong in this case and may change between versions.
- `receipt-id` is present when the frame that caused the error asked for a receipt.

Titan closes the connection after every `ERROR`, once the write completes or fails.

| Code | Message | Sent when |
| --- | --- | --- |
| `1000` | Queue full | The destination queue has no room for the message, or is paused under pressure |
| `1001` | Queue paused | The destination queue was paused by an operator |
| `1002` | Message too large | The message alone exceeds the queue byte limit |
| `1003` | Queue closed | The destination queue is closed |
| `2000` | Not connected | A frame other than `CONNECT` arrived before `CONNECT` |
| `2001` | Already connected | A second `CONNECT` arrived on the same connection |
| `2002` | Unsupported version | `accept-version` does not include the server's STOMP version |
| `2003` | CONNECT timeout | `CONNECT` did not arrive within `connect-timeout-millis` |
| `2004` | Authentication failed | The server has an `auth` block and the `login` or `passcode` of `CONNECT` is missing or wrong |
| `2100` | Frame too large | A frame exceeded `max-frame-length` |
| `2101` | Invalid frame | A frame could not be parsed, named an unknown command, or used a command only servers send |
| `3000` | Invalid SUBSCRIBE | `id` or `destination` is missing, or `group` or `destination` is malformed |
| `3001` | Too many subscriptions | The connection already holds `max-subscriptions-by-client` subscriptions |
| `3002` | Duplicate subscription | The subscription `id` is already in use on this connection |
| `3100` | Invalid UNSUBSCRIBE | `id` is missing |
| `3101` | Unknown subscription | No subscription has that `id` |
| `3200` | Invalid SEND | `destination` is missing, or `group` or `destination` is malformed |
| `3201` | Dispatch failed | The message could not be dispatched for a reason other than a queue refusal |
| `3202` | No subscriptions | No subscriber matched; sent only by the built-in SEND handler that runs without the dispatch module, when it is set to report this |
| `3300` | Invalid ACK | `id` is missing on `ACK` or `NACK` |
| `3301` | Invalid transaction | `transaction` is missing on `BEGIN`, `COMMIT`, or `ABORT` |
| `3302` | Unknown transaction | No transaction has that id |
| `3303` | Duplicate transaction | `BEGIN` named a transaction that already exists |

Codes `1000` to `1003` are queue refusals and match `DispatchResult.code()`. The
native Titan client turns them into `DispatchRejectException` when the `ERROR`
carries the request's `receipt-id`; every other code, or a `message` that does
not start with one, fails the request with a general STOMP failure.

Codes may be added before Titan 1.0. A client should treat an unknown code as a
general failure.
