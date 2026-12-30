# Cimi Teams dispatch worker

Use this Node.js 22+ process with the local V5 Java server, Kafka broker, and development gateway. Java owns task state, access checks, and message persistence. The worker needs no database connection.

## Run the local driver

For the complete stack, run [scripts/v5/start.sh](../scripts/v5/start.sh) from the repository root. It starts one worker and provides its rotating token file. The steps below cover running a worker separately.

1. Start Java with the `core` and `scheduler` roles, the Outbox relay, and the mailbox wake scan enabled. Start the [local gateway](../scripts/v5/local-gateway.mjs) with `TEAMS_WORKER_TOKEN_FILE` set to an absolute path in its private run directory.
2. Run these commands at the repository root.

```sh
npm --prefix worker ci
npm --prefix worker run build
node worker/dist/main.js
```

3. Wait for `worker.ready`. Ask a scheduled Bot "上周华东退货率上涨，应该先看什么？" in a discussion. Check for `turn.acked` with `ack` equal to `DONE`. Match its `finalMessageId` to the persisted message. The reply includes `4.2%`, `本地样例`, and the first eight characters of the activation ID.
4. Stop the worker with Ctrl+C. The worker cancels active providers and reports unfinished work for retry when the lease still permits it.

The local driver uses the referenced message, task, or steering instruction in the Java context. For user-provided rows after a `门店,有效订单,退货单` header it groups the data and calculates a weighted return rate. Rows after `订单号,支付流水号,支付状态` are grouped by order and deduplicated by payment ID. The worker flags orders with multiple distinct successful payments for human review. Conflicting rows stop the calculation. It uses the V5 review ledger for sample return rates when no rows are supplied. A report is Markdown text in the conversation. This driver cannot publish an artifact, grant permissions, certify a delivery, query a live ledger, or send an external message.

## Configure the process

| Variable | Default | Use |
| --- | --- | --- |
| `TEAMS_GRPC_ADDRESS` | `127.0.0.1:19090` | Java gRPC address. The development transport is plaintext. Keep it on an isolated local network. |
| `TEAMS_KAFKA_BOOTSTRAP` | `127.0.0.1:19092` | Comma-separated broker addresses for `teams.mailbox`. |
| `TEAMS_WORKER_ID` | Random per process | Use a distinct ID for each live process. |
| `TEAMS_WORKER_TOKEN_FILE` | Unset | Raw worker JWT. Each RPC and stream connection reads the current file. |
| `TEAMS_WORKER_TOKEN` | Unset | Raw JWT for one run. A configured token file takes precedence. |
| `TEAMS_WORKER_DRIVER` | `local` | Set `acp` only when the designated provider and workspace are ready. |
| `TEAMS_ACP_EXECUTABLE` | `opencode` | Executable that accepts the single argument `acp`. |

Use a worker JWT with `teams.worker` scope. The client adds the Bearer prefix. Keep the token out of the repository. The worker ignores malformed wake events and retries transient Kafka subscription errors up to five times. The Java Outbox uses `eventType` and version `"1.0"`. The worker normalizes this pair before validating the [mailbox schema](../contracts/events/mailbox-ready.schema.json).

## Run the optional ACP driver

Run the worker and provider in an isolated environment with the authorized Java workspace mounted at its absolute path. Java uses `/teams/<teamId>` or `/teams/<teamId>/tasks/<rootTaskId>`. Configure the provider there. The worker passes the executable search path, locale, and OpenCode model and permission settings to the child process. It does not forward the worker JWT or other environment credentials.

Use a provider that supports ACP v1 over stdio and HTTP MCP. For each turn the worker starts a fresh process, requests a fresh Java bootstrap, and places a Java-issued member credential in the Teams MCP authorization header. Java must advertise a reachable `teams.mcp.server-url`. Tool approval uses Java permission tickets, push notifications, and a 15-second fallback poll. A failed provider never falls back to a local answer.

The development driver does not cache processes or load prior ACP sessions. It reports zero token counts when no input or output breakdown is available. Use provider accounting for billing. The automated ACP checks use a controlled subprocess without a model account.

## Verify changes

```sh
npm --prefix worker run lint
npm --prefix worker test
```

The tests regenerate TypeScript stubs directly from [worker.proto](../contracts/proto/cimi/teams/worker/v1/worker.proto), compile the package, and exercise loopback gRPC and stdio. A Kafka wake is a notification. Java holds the claim through `CompleteTurn` and `AckBatch`. When an RPC response is lost, the worker retries the identical completion or acknowledgement without rerunning the provider.

With Docker running and `apache/kafka:3.9.1` available locally, use `npm --prefix worker run test:kafka` for a cold broker test. It starts a disposable Kafka instance on a random loopback port, drives the compiled CLI against a test gRPC server, and stops both processes.
