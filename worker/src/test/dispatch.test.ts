import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { acpDriver } from "../acp.js";
import { type ExecutionDriver, TurnError } from "../driver.js";

import { activationId, fencingToken, fixture, memberSessionId, receipt } from "./fixture.js";

test("the gRPC wire retains the 64-bit fence, draft, attempt and Java cursor; replay gets no work", async (t) => {
  const { run, received } = await fixture(t);
  await run();
  await run();
  assert.equal(received.claims.length, 2);
  assert.deepEqual(
    received.reports.map((r) => [r.status, r.statusSeq, r.fencingToken]),
    [
      ["SUBMITTED", 1, fencingToken],
      ["RUNNING", 2, fencingToken],
    ],
  );
  assert.equal(received.completions.length, 1);
  assert.equal(received.credentials.length, 0);
  const [turn] = received.completions;
  assert.ok(turn);
  assert.equal(turn.consumedSeq, 400n);
  assert.match(turn.finalText, /4\.2%/);
  assert.equal(turn.outcome, "SUCCEEDED");
  assert.equal(turn.usage?.model, "cimi-local-v5");
  assert.equal(turn.fencingToken, fencingToken);
  assert.ok(received.progress.length > 1);
  assert.equal(
    received.progress
      .map(({ event }, i) => {
        const frame = received.progress[i];
        assert.equal(frame?.seq, BigInt(i + 1));
        assert.equal(frame?.draftId, "draft");
        assert.equal(frame?.attempt, 2);
        assert.equal(frame?.fencingToken, fencingToken);
        return event?.$case === "textDelta" && event.value.text;
      })
      .join(""),
    turn.finalText,
  );
  assert.deepEqual(received.acks, [
    {
      ...receipt,
      acks: [
        { itemId: "item-1", result: "DONE", note: "" },
        { itemId: "item-2", result: "DONE", note: "" },
      ],
    },
  ]);
});

const agent = fileURLToPath(new URL("acp-agent.js", import.meta.url));

test("stdio ACP uses a per-session MCP endpoint and bridges permission without exposing tool secrets", async (t) => {
  const { dispatch, received, run } = await fixture(
    t,
    acpDriver(process.execPath, [agent, "normal"]),
  );
  void dispatch.watch();
  await run();
  assert.deepEqual(received.credentials, [{ ...receipt, memberSessionId }]);
  assert.equal(received.permissions[0]?.argsDigest, "/reports/today?token=[redacted]");
  assert.deepEqual(received.permissions[0]?.offeredOptions, ["ALLOW_ONCE", "REJECT_ONCE"]);
  assert.equal(received.reports.at(-1)?.providerSessionId, "acp-fixture");
  assert.deepEqual(
    received.progress.map((p) => p.event?.$case),
    ["toolStart", "toolUpdate", "textDelta"],
  );
  assert.equal(received.completions[0]?.finalText, "ACP response");
  await dispatch.heartbeat();
  await dispatch.heartbeat();
  assert.equal(received.heartbeats[0]?.processes[0]?.stopped, true);
  assert.equal(received.heartbeats[1]?.processes.length, 0);
});

test("provider refusal never falls back to local success", async (t) => {
  const { received, run } = await fixture(t, acpDriver(process.execPath, [agent, "refusal"]));
  await run();
  assert.equal(received.completions[0]?.outcome, "FAILED");
  assert.equal(received.completions[0]?.errorCode, "REFUSAL");
  assert.equal(received.acks[0]?.acks[0]?.result, "FAILED");
});

test("an ACP agent exiting mid-turn fails without advancing the cursor", async (t) => {
  const { received, run } = await fixture(t, acpDriver(process.execPath, [agent, "disconnect"]));
  await run();
  assert.equal(received.completions[0]?.errorCode, "ACP_DISCONNECTED");
  assert.equal(received.completions[0]?.consumedSeq, 0n);
  assert.equal(received.acks[0]?.acks[0]?.result, "FAILED_RETRYABLE");
});

test("busy teams defer to the Java scan", async (t) => {
  const { run, received, state } = await fixture(t);
  state.blocked = true;
  await run();
  assert.equal(received.reports.length, 0);
  assert.equal(received.acks.length, 0);
});

test("a lost response retries the same completion and a concurrent cancellation never confirms DONE", async (t) => {
  const { run, received, state } = await fixture(t);
  state.retryComplete = true;
  state.cancelled = true;
  await run();
  assert.equal(received.completions.length, 2);
  assert.deepEqual(received.completions[0], received.completions[1]);
  assert.equal(received.acks[0]?.acks[0]?.result, "SKIPPED");
});

test("an execution failure does not publish partial text or advance the cursor", async (t) => {
  const { run, received } = await fixture(t, {
    kind: "local",
    async execute(input) {
      input.emit({ $case: "textDelta", value: { text: "partial" } });
      throw new TurnError("OFFLINE", "provider unavailable", true);
    },
  });
  await run();
  const [result] = received.completions;
  assert.ok(result);
  assert.equal(result.outcome, "FAILED");
  assert.equal(result.errorCode, "OFFLINE");
  assert.equal(result.finalText, "");
  assert.equal(result.consumedSeq, 0n);
  assert.equal(received.acks[0]?.acks.at(-1)?.result, "FAILED_RETRYABLE");
});

const waitingDriver: ExecutionDriver = {
  kind: "local",
  async execute(input) {
    const decision = await input.permission({
      toolCallId: "tool",
      toolKind: "read",
      title: "read",
      argsDigest: "summary",
      offeredOptions: ["ALLOW_ONCE", "REJECT_ONCE"],
      rulePatternHint: "",
    });
    input.emit({ $case: "textDelta", value: { text: decision } });
    return { model: "test", inputTokens: 3n, outputTokens: 1n, cachedTokens: 0n };
  },
};

test("permission push wakes the fenced ticket lookup; wait time and execution time stay separate", async (t) => {
  const { dispatch, received, state, run } = await fixture(t, waitingDriver);
  state.ttl = 120;
  void dispatch.watch();
  await run();
  const [result] = received.completions;
  assert.ok(result?.usage);
  assert.equal(result.finalText, "ALLOW_ONCE");
  assert.deepEqual(received.queries, [{ ...receipt, todoId: "todo" }]);
  assert.deepEqual(received.renewals, [{ ...receipt, memberSessionId }]);
  assert.equal(received.controls[0]?.result, "OK");
  assert.ok(result.usage.waitDurationMs > 0n);
  assert.equal(result.usage.durationMs, result.usage.waitDurationMs + result.usage.activeExecMs);
});

test("a lease lost during approval aborts the provider without a stale completion or ack", async (t) => {
  const { state, run, received } = await fixture(t, waitingDriver);
  state.ttl = 120;
  state.fenced = true;
  await run();
  assert.equal(received.renewals.length, 1);
  assert.equal(received.completions.length, 0);
  assert.equal(received.acks.length, 0);
});

test("the heartbeat lists claimed work before reconciliation and enforces a durable abort", async (t) => {
  const { dispatch, received, state, permissionStarted, run } = await fixture(t, waitingDriver);
  state.abort = true;
  const completion = run();
  await permissionStarted;
  await dispatch.heartbeat();
  await completion;
  assert.deepEqual(received.heartbeats[0]?.runningActivationIds, [activationId]);
  assert.equal(received.completions[0]?.outcome, "CANCELLED");
  assert.equal(received.acks[0]?.acks[0]?.result, "SKIPPED");
});
