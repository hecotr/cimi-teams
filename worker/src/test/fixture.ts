import type { TestContext } from "node:test";
import { setTimeout as sleep } from "node:timers/promises";
import { createServer, ServerError, Status } from "nice-grpc";
import { Dispatch } from "../dispatch.js";
import * as wire from "../generated/cimi/teams/worker/v1/worker.js";
import { localDriver } from "../local.js";
import { connect } from "../rpc.js";

export const memberSessionId = "a".repeat(32);
export const activationId = "abcdef12-activation";
export const fencingToken = 9007199254740993n;
export const receipt = { activationId, fencingToken };
const claim = wire.ClaimBatchResponse.create({
  ...receipt,
  requestId: "req",
  draftId: "draft",
  attempt: 2,
  items: [{ itemId: "item-1" }, { itemId: "item-2" }],
  session: {
    memberSessionId,
    memberDisplayName: "分析师",
    providerCode: "OPENCODE_ACP",
    workspaceRootPath: process.cwd(),
  },
});
const context = wire.ActivationContext.create({
  consumedSeqAfter: 400n,
  deltaMessages: [{ messageId: "msg", senderType: "HUMAN", text: "上周华东退货率？" }],
  triggers: [{ refType: "MESSAGE", refId: "msg" }],
});

export async function fixture(t: TestContext, driver = localDriver) {
  const server = createServer();
  const received = {
    claims: [] as wire.ClaimBatchRequest[],
    reports: [] as wire.ReportRequest[],
    progress: [] as wire.ProgressEvent[],
    completions: [] as wire.CompleteTurnRequest[],
    acks: [] as wire.AckBatchRequest[],
    renewals: [] as wire.RenewLeaseRequest[],
    heartbeats: [] as wire.ReportAliveRequest[],
    controls: [] as wire.AckControlRequest[],
    queries: [] as wire.GetPermissionDecisionRequest[],
    credentials: [] as wire.IssueMcpCredentialRequest[],
    permissions: [] as wire.RequestPermissionRequest[],
  };
  const state = {
    ttl: 60000,
    fenced: false,
    retryComplete: false,
    blocked: false,
    abort: false,
    hasMoreReady: false,
    cancelled: false,
  };
  const serverAbort = new AbortController();
  const permissionStarted = new Promise<void>((resolve) =>
    serverAbort.signal.addEventListener("abort", () => resolve()),
  );
  const command = wire.ControlCommand.create({
    commandId: "control",
    type: "PERMISSION_DECIDED",
    activationId,
    permissionDecision: { todoId: "todo", decision: "ALLOW_ONCE" },
  });
  server.add(wire.MailboxServiceDefinition, {
    async claimBatch(req) {
      received.claims.push(req);
      if (state.blocked) throw new ServerError(Status.RESOURCE_EXHAUSTED, "[MB_4291] limit");
      if (received.claims.length > 1 && !state.hasMoreReady) return {};
      return { ...claim, leaseExpiresAt: new Date(Date.now() + state.ttl) };
    },
    async renewLease(req) {
      received.renewals.push(req);
      if (state.fenced) throw new ServerError(Status.FAILED_PRECONDITION, "[MB_4091] stale");
      return { leaseExpiresAt: new Date(Date.now() + 60000) };
    },
    async ackBatch(req) {
      received.acks.push(req);
      return { hasMoreReady: state.hasMoreReady && received.acks.length === 1 };
    },
    async releaseLease() {
      throw new Error("A terminal claim cannot be released");
    },
  });
  server.add(wire.ReconcileServiceDefinition, {
    async reportAlive(req) {
      received.heartbeats.push(req);
      return { activationIdsToAbort: state.abort ? [activationId] : [] };
    },
  });
  server.add(wire.ContextServiceDefinition, {
    async getActivationContext() {
      return context;
    },
  });
  server.add(wire.ExecutionContextServiceDefinition, {
    async issueMcpCredential(request) {
      received.credentials.push(request);
      return { mcpUrl: "http://127.0.0.1/mcp", credential: "fixture-mcp" };
    },
  });
  server.add(wire.PermissionServiceDefinition, {
    async requestPermission(request) {
      received.permissions.push(request);
      serverAbort.abort();
      return { status: "PENDING", todoId: "todo", expiresAt: new Date(Date.now() + 4000) };
    },
    async getPermissionDecision(req) {
      received.queries.push(req);
      return { status: "DECIDED", decision: "ALLOW_ONCE", source: "HUMAN" };
    },
  });
  server.add(wire.ControlServiceDefinition, {
    async *watchControls(_, { signal }) {
      await permissionStarted;
      await sleep(100);
      yield command;
      await sleep(5000, undefined, { signal }).catch(() => {});
    },
    async ackControl(req) {
      received.controls.push(req);
      return {};
    },
  });
  server.add(wire.ActivationServiceDefinition, {
    async report(req) {
      received.reports.push(req);
      return {};
    },
    async streamProgress(stream) {
      let lastAcceptedSeq = 0n;
      for await (const event of stream) {
        received.progress.push(event);
        lastAcceptedSeq = event.seq;
      }
      return { lastAcceptedSeq };
    },
    async completeTurn(req) {
      received.completions.push(req);
      if (state.retryComplete && received.completions.length === 1)
        throw new ServerError(Status.UNAVAILABLE, "uncertain");
      return {
        finalMessageId: req.outcome === "SUCCEEDED" && !state.cancelled ? "message-id" : "",
      };
    },
  });
  const port = await server.listen("127.0.0.1:0");
  const address = `127.0.0.1:${port}`;
  const dispatch = new Dispatch(connect(address), "worker-test", driver);
  t.after(async () => {
    await dispatch.close();
    server.forceShutdown();
  });
  function run() {
    return dispatch.wake(memberSessionId).then((job) => job?.done);
  }
  return { address, dispatch, received, state, run, command, permissionStarted };
}
