import { PassThrough } from "node:stream";
import { setTimeout as sleep } from "node:timers/promises";
import { type ExecutionDriver, TurnError, type TurnInput } from "./driver.js";
import type {
  ClaimBatchResponse,
  CompleteTurnRequest,
  ControlCommand,
  ProgressEvent,
  Usage,
} from "./generated/cimi/teams/worker/v1/worker.js";
import { failure, log, type Rpc, retryTransport, timeout } from "./rpc.js";

export type Claim = ClaimBatchResponse & {
  session: NonNullable<ClaimBatchResponse["session"]>;
  leaseExpiresAt: Date;
};

export class Turn {
  private readonly controller = new AbortController();
  private readonly signal = this.controller.signal;
  private readonly pending = new Map<string, AbortController>();
  private waitingSince = 0;
  private waitMs = 0;
  private readonly fence;
  private readonly lease;
  private readonly draft;
  private renewal?: NodeJS.Timeout;

  constructor(
    private rpc: Rpc,
    readonly claim: Claim,
    private driver: ExecutionDriver,
  ) {
    const { activationId, fencingToken, draftId, attempt, session } = claim;
    this.fence = { activationId, fencingToken };
    this.lease = { ...this.fence, memberSessionId: session.memberSessionId };
    this.draft = { ...this.fence, draftId, attempt };
  }

  stop(reason = new TurnError("CANCELLED", "Java cancelled this activation")) {
    this.controller.abort(reason);
  }

  control(command: ControlCommand) {
    switch (command.type) {
      case "PERMISSION_DECIDED": {
        const waiter = this.pending.get(command.permissionDecision?.todoId ?? "");
        waiter?.abort();
        return Boolean(waiter);
      }
      case "CANCEL_ACTIVATION":
      case "CLOSE_MEMBER_SESSION":
      case "REVOKE_CREDENTIAL":
        this.stop();
        return true;
      default:
        return false;
    }
  }

  private async permission(request: Parameters<TurnInput["permission"]>[0]) {
    this.signal.throwIfAborted();
    const server = this.rpc.permission;
    const ticket = await server.requestPermission(
      { ...this.fence, ...request },
      timeout(this.signal),
    );
    if (ticket.status === "DECIDED") return ticket.decision;
    const { todoId, expiresAt } = ticket;
    if (ticket.status !== "PENDING" || !todoId || !expiresAt) {
      throw new TurnError("BAD_TICKET", "Missing permission ticket or expiry");
    }
    if (this.pending.size === 0) this.waitingSince = performance.now();
    try {
      while (true) {
        const pushed = new AbortController();
        this.pending.set(todoId, pushed);
        const remaining = expiresAt.getTime() - Date.now();
        if (remaining > 0) {
          await sleep(Math.min(15000, remaining), undefined, {
            signal: AbortSignal.any([this.signal, pushed.signal]),
          }).catch(() => this.signal.throwIfAborted());
        }
        // A push accelerates the same fenced lookup used after reconnect and at expiry.
        const result = await retryTransport(() =>
          server.getPermissionDecision({ ...this.fence, todoId }, timeout(this.signal)),
        );
        if (result.status === "DECIDED") return result.decision;
        if (Date.now() >= expiresAt.getTime()) {
          throw new TurnError("TICKET_EXPIRED", "Permission expired without a decision");
        }
      }
    } finally {
      this.pending.delete(todoId);
      if (this.pending.size === 0) this.waitMs += performance.now() - this.waitingSince;
    }
  }

  private renew(expiresAt: Date) {
    const remaining = expiresAt.getTime() - Date.now();
    if (remaining <= 0) throw new TurnError("LEASE_LOST", "Lease expired");
    this.renewal = setTimeout(async () => {
      try {
        const response = await this.rpc.mailbox.renewLease(this.lease, timeout(this.signal));
        if (this.signal.aborted) return;
        if (!response.leaseExpiresAt) throw new Error("Missing renewed lease expiry");
        this.renew(response.leaseExpiresAt);
      } catch (error) {
        this.stop(new TurnError("LEASE_LOST", failure(error).message));
      }
    }, remaining / 2);
  }

  private async execute() {
    const { activationId, requestId, session } = this.claim;
    const report = (status: string, statusSeq: number, providerSessionId = "") =>
      this.rpc.activation.report(
        { ...this.fence, status, statusSeq, providerSessionId, at: new Date() },
        timeout(this.signal),
      );
    await report("SUBMITTED", 1);
    const context = await this.rpc.context.getActivationContext(
      { ...this.fence, forceBootstrap: true },
      timeout(this.signal),
    );
    this.signal.throwIfAborted();
    const events = new PassThrough({ objectMode: true });
    let seq = 0n;
    let finalText = "";
    const stream = this.rpc.activation
      .streamProgress(events, { signal: this.signal })
      .catch((error) => this.controller.abort(error));
    const tokens = await this.driver
      .execute({
        activationId,
        requestId,
        session,
        context,
        signal: this.signal,
        ready: async (providerSessionId) => {
          await report("RUNNING", 2, providerSessionId);
        },
        issueMcpCredential: () =>
          this.rpc.execution.issueMcpCredential(this.lease, timeout(this.signal)),
        permission: (request) => this.permission(request),
        emit: (event) => {
          this.signal.throwIfAborted();
          if (event.$case === "textDelta") finalText += event.value.text;
          events.write({ ...this.draft, seq: ++seq, event } satisfies ProgressEvent);
        },
      })
      .finally(() => events.end());
    const watchdog = setTimeout(
      () =>
        this.stop(new TurnError("STREAM_TIMEOUT", "Waiting for progress receipt timed out", true)),
      5000,
    );
    try {
      const accepted = await stream;
      this.signal.throwIfAborted();
      if (accepted?.lastAcceptedSeq !== seq) {
        throw new TurnError("INCOMPLETE_STREAM", "Progress stream ended early", true);
      }
      if (!finalText.trim()) throw new TurnError("EMPTY_OUTPUT", "Driver returned no text");
      return { tokens, finalText, consumedSeq: context.consumedSeqAfter };
    } finally {
      clearTimeout(watchdog);
    }
  }

  async run(): Promise<boolean> {
    const started = performance.now();
    const { activationId, attempt } = this.claim;
    const usage: Usage = {
      inputTokens: 0n,
      outputTokens: 0n,
      cachedTokens: 0n,
      durationMs: 0n,
      activeExecMs: 0n,
      waitDurationMs: 0n,
      model: this.driver.kind,
    };
    let result: Pick<
      CompleteTurnRequest,
      | "outcome"
      | "stopReason"
      | "finalText"
      | "consumedSeq"
      | "retryable"
      | "errorCode"
      | "errorMessage"
    >;
    try {
      this.renew(this.claim.leaseExpiresAt);
      const output = await this.execute();
      this.signal.throwIfAborted();
      Object.assign(usage, output.tokens);
      result = {
        outcome: "SUCCEEDED",
        stopReason: "end_turn",
        finalText: output.finalText,
        consumedSeq: output.consumedSeq,
        retryable: false,
        errorCode: "",
        errorMessage: "",
      };
    } catch (error) {
      const problem = failure(this.signal.reason ?? error);
      if (problem.code === "LEASE_LOST" || problem.code === "MB_4091") throw problem;
      const cancelled = problem.code === "CANCELLED";
      result = {
        outcome: cancelled ? "CANCELLED" : "FAILED",
        stopReason: cancelled ? "cancelled" : problem.stopReason,
        finalText: "",
        consumedSeq: 0n,
        retryable: problem.retryable,
        errorCode: problem.code,
        errorMessage: problem.message.slice(0, 1024),
      };
    } finally {
      clearTimeout(this.renewal);
      this.controller.abort();
    }
    usage.durationMs = BigInt(Math.round(performance.now() - started));
    usage.waitDurationMs = BigInt(Math.round(this.waitMs));
    usage.activeExecMs = usage.durationMs - usage.waitDurationMs;
    const command = { ...this.draft, ...result, usage, endedAt: new Date(), yieldKind: "NONE" };
    const completed = await retryTransport(() =>
      this.rpc.activation.completeTurn(command, timeout()),
    );
    // A concurrent Java cancellation can win the terminal CAS and return no final message.
    const delivered = result.outcome === "SUCCEEDED" && Boolean(completed.finalMessageId);
    const ack = delivered
      ? "DONE"
      : result.outcome !== "FAILED"
        ? "SKIPPED"
        : result.retryable
          ? "FAILED_RETRYABLE"
          : "FAILED";
    const acks = this.claim.items.map(({ itemId }) => ({
      itemId,
      result: ack,
      note: result.errorCode,
    }));
    const response = await retryTransport(() =>
      this.rpc.mailbox.ackBatch({ ...this.fence, acks }, timeout()),
    );
    log("turn.acked", {
      activationId,
      attempt,
      driver: this.driver.kind,
      ack,
      errorCode: result.errorCode,
      finalMessageId: completed.finalMessageId,
    });
    return response.hasMoreReady;
  }
}
