# Monitoring and CLI

Titan exposes a local HTTP monitor and a terminal-first CLI for inspecting a
running node. To send metrics to an OpenTelemetry collector instead, see
[OpenTelemetry metrics](opentelemetry.md). To let Prometheus scrape the monitor,
see [Prometheus metrics](prometheus.md).

## Enable the monitor

```yaml
titan:
  monitor:
    enabled: true
    host: 127.0.0.1
    port: 7777
    # token: change-me
```

Keep the monitor bound to a private or loopback interface unless you have added
appropriate network controls and authentication.

The monitor serves plain HTTP unless it has a `tls` block, so a token set
without TLS crosses the network unencrypted. The token also allows creating,
pausing and deleting queues. When the monitor is reachable from other hosts,
turn on TLS:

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

The `tls` block takes the same keys as the server's
[TLS settings](../reference/configuration.md#tls), and may use a different key
store. With TLS on, the monitor no longer answers plain HTTP. Use `https://` in
the URLs below and in the CLI's `--addr`. The CLI checks the certificate
against the operating system's trusted certificates and has no option for
another CA.

## HTTP endpoints

```bash
curl http://localhost:7777/titan/monitor/health
curl http://localhost:7777/titan/monitor/snapshot
curl http://localhost:7777/titan/monitor/metrics
curl http://localhost:7777/titan/monitor/queues
curl 'http://localhost:7777/titan/monitor/queues?group=market'
```

Use the health endpoint for a lightweight availability check. Use snapshots for
the broader runtime view and the queues endpoint when investigating dispatcher
capacity or pressure.

The snapshot's `connections` section counts STOMP connections, sessions (those
that completed CONNECT), and subscriptions across every server in the process.
It uses the same counts as the
[OpenTelemetry connection metrics](opentelemetry.md#metrics).

The `dispatch` section counts messages since the process started: received by a
queue, refused (one field per reason), handed to the exporter, dropped by a
dispatch handler, delivery attempts, and export timeouts and errors. These are
the values behind the [OpenTelemetry dispatch metrics](opentelemetry.md#metrics).

The `stomp` section counts the `ERROR` frames sent since the process started, by
[error code](../reference/error-codes.md) name, with `other` for frames that
carry no Titan code.

The `eventLoops` section has one entry per loop type (`primary`, `secondary`,
`task`) with the number of running loops, the task queue length of the loop
that is furthest behind, and the nanoseconds the loops spent working instead of
waiting. See the
[OpenTelemetry event loop metrics](opentelemetry.md#metrics).

A queue is named by its destination **group** and its destination together, so
`/orders` in `market` and `/orders` in `default` are two queues. Without a
`group` parameter the queues endpoint lists every group. With one it lists that
group alone, and a group holding no queues comes back as an empty list.

On a change (create, pause, resume, purge, delete) the `group` parameter names
the queue to act on. Leaving it out means the `default` group; a name outside
`^[a-zA-Z0-9_-]{1,64}$` is answered with `400` rather than being replaced by a
group the caller did not ask for. A change never creates a group it did not
find, except for creation, which brings the group into existence with the queue.
The `destination` of a change names one queue; a
[pattern](../concepts/destinations.md#patterns) such as `/orders/*` is answered
with `400`.

## Terminal dashboard

Prebuilt releases include `titan-cli-<version>-<os>-<arch>.tar.gz` archives.

```bash
tar -xzf titan-cli-0.9.2-linux-amd64.tar.gz
./titan --addr http://localhost:7777
```

The CLI is also published as `ghcr.io/traffic-hunter/titan-cli`. When Titan is
running through this repository's Compose configuration, start the dashboard
with:

```bash
docker compose --profile tools run --rm titan-cli
```

For standalone containers, place the server and CLI on the same Docker network
and address the server by its container name:

```bash
docker network create titan
docker run --detach --name titan --network titan \
  -p 61613:61613 -p 127.0.0.1:7777:7777 \
  ghcr.io/traffic-hunter/titan:latest
docker run --rm -it --network titan \
  ghcr.io/traffic-hunter/titan-cli:latest \
  --addr http://titan:7777
```

Select a view or produce automation-friendly output:

```bash
./titan --addr http://localhost:7777 --view queues
./titan --addr http://localhost:7777 --view queues --group market
./titan --addr http://localhost:7777 --view jvm --interval 1s --timeout 3s
./titan --addr http://localhost:7777 --no-color --once
```

The queue table has a `GROUP` column and sorts by group, then destination, so
two queues that share a destination stay apart. `--group` narrows the table to
one group; the JVM and channel figures stay server-wide and are labelled as
such.

## Manage queues

When the monitor is protected, provide its token through the environment:

```bash
export TITAN_MONITOR_TOKEN=<monitor-token>
./titan --addr http://localhost:7777 queue list
./titan --addr http://localhost:7777 queue create /orders --max-pending-bytes 1048576
./titan --addr http://localhost:7777 queue delete /orders
```

Every queue subcommand takes `--group`:

```bash
./titan --addr http://localhost:7777 queue list --group market
./titan --addr http://localhost:7777 queue create /orders --group market --max-pending-bytes 67108864
./titan --addr http://localhost:7777 queue pause /orders --group market
./titan --addr http://localhost:7777 queue resume /orders --group market
./titan --addr http://localhost:7777 queue purge /orders --group market
./titan --addr http://localhost:7777 queue delete /orders --group market
```

`queue list` without `--group` lists every group. A change without `--group`
targets the `default` group, so confirm the group before deleting: `/orders` in
`market` is not the `/orders` you see in `default`. Results name the queue as
`group:destination` in full, even where the table had to truncate a column.

The interactive `Management` menu asks for the group before the destination.
Leaving it empty means the default group for a change and every group for a
listing.

Deleting a queue affects live runtime state. Inspect it first and reserve
`--force` for cases where dropping active state is intentional. Deleting the
last queue of a group leaves the group behind with nothing in it, and an empty
group is invisible here: the `N queues in N groups` summary counts the groups
that currently hold a queue. Each queue carries its own pending messages,
consumer, and byte limit, so a destination held in ten groups is ten times the
runtime cost of one. See
[what a group costs](../concepts/destinations.md#what-a-group-costs).

## Keep the server, CLI, and runner in step

The server, the CLI, and the performance runner share one contract for queue
groups and are released together. The CLI refuses a queue listing whose entries
carry no group rather than guessing `default`, because guessing would show one
queue under another queue's name. Upgrade all three at once; a CLI that reports
`update the Titan server and CLI together` is talking to a server that predates
groups.

The performance test names a group as well:

```bash
./titan perf-test --group market --destination /queue/perf-test
```

The subscription, the warm-up publishes, and the measured publishes all use that
one group, and the report prints the `group:destination` it measured.
