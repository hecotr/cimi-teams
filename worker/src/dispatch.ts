import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";
import { ClientError, Status } from "nice-grpc";
import { type ExecutionDriver, TurnError } from "./driver.js";
import type { ControlCommand, WorkerProcess } from "./generated/cimi/teams/worker/v1/worker.js";
import { failure, log, type Rpc, timeout } from "./rpc.js";
import { Turn } from "./turn.js";

type Active = { turn: Turn; done: Promise<void> };

export class Dispatch {
  private readonly running = new Map<string, Active>();
  private readonly processes = new Map<string, WorkerProcess>();
  private readonly shutdown = new AbortController();
  private queue = Promise.resolve();

  constructor(
    private rpc: Rpc,
    private workerId: string,
    private driver: ExecutionDriver,
  ) {}

  // ReportAlive treats every unlisted claim as lost. Never snapshot while ClaimBatch is in flight.
  private serialize<T>(operation: () => Promise<T>) {
    const result = this.queue.then(operation);
    this.queue = result.then(
      () => {},
      () => {},
    );
    return result;
  }

  wake(memberSessionId: string) {
    return this.serialize(async () => {
      // Java's wake scan retains READY items during local or team backpressure.
      if (this.shutdown.signal.aborted || this.running.size >= 8) return;
      for (const { turn } of this.running.values()) {
        if (turn.claim.session.memberSessionId === memberSessionId) return;
      }
      const claim = await this.rpc.mailbox
        .claimBatch({ memberSessionId, workerId: this.workerId, maxItems: 20 }, timeout())
        .catch((error) => {
          if (
            error instanceof ClientError &&
            [
              Status.ALREADY_EXISTS,
              Status.RESOURCE_EXHAUSTED,
              Status.NOT_FOUND,
              Status.FAILED_PRECONDITION,
            ].includes(error.code)
          ) {
            log("claim.deferred", { memberSessionId, code: failure(error).code });
            return;
          }
          throw error;
        });
      if (!claim?.items.length) return;
      const { activationId, session, leaseExpiresAt } = claim;
      if (
        !activationId ||
        !claim.draftId ||
        !claim.requestId ||
        session?.memberSessionId !== memberSessionId ||
        !leaseExpiresAt ||
        claim.fencingToken <= 0n ||
        claim.attempt < 1 ||
        claim.items.some((item) => !item.itemId)
      ) {
        throw new TurnError("INVALID_CLAIM", "Invalid claim received");
      }
      const turn = new Turn(this.rpc, { ...claim, session, leaseExpiresAt }, this.driver);
      if (this.driver.kind === "acp") {
        this.processes.set(activationId, {
          instanceId: randomUUID(),
          activationId,
          idleSeconds: 0n,
          stopped: false,
        });
      }
      const done = this.execute(turn);
      this.running.set(activationId, { turn, done });
      return { done };
    });
  }

  private async execute(turn: Turn) {
    const { activationId, session } = turn.claim;
    try {
      const more = await turn.run().finally(() => {
        this.running.delete(activationId);
        const process = this.processes.get(activationId);
        if (process) process.stopped = true;
      });
      if (more) await this.wake(session.memberSessionId);
    } catch (error) {
      log("turn.error", {
        activationId,
        code: failure(error).code,
        message: failure(error).message,
      });
    }
  }

  heartbeat() {
    return this.serialize(async () => {
      const processes = Array.from(this.processes.values(), (p) => ({ ...p }));
      const response = await this.rpc.reconcile.reportAlive(
        {
          workerId: this.workerId,
          runningActivationIds: [...this.running.keys()],
          processes,
        },
        timeout(),
      );
      for (const id of response.activationIdsToAbort) this.running.get(id)?.turn.stop();
      for (const process of processes) {
        if (process.stopped) this.processes.delete(process.activationId);
        else if (response.processInstancesToStop.includes(process.instanceId)) {
          this.running.get(process.activationId)?.turn.stop();
        }
      }
    });
  }

  private handle(command: ControlCommand) {
    if (command.activationId) {
      const current = this.running.get(command.activationId);
      return (
        current &&
        (!command.memberSessionId ||
          command.memberSessionId === current.turn.claim.session.memberSessionId) &&
        current.turn.control(command)
      );
    }
    if (command.type !== "CLOSE_MEMBER_SESSION" && command.type !== "REVOKE_CREDENTIAL")
      return false;
    for (const { turn } of this.running.values()) {
      if (turn.claim.session.memberSessionId === command.memberSessionId)
        return turn.control(command);
    }
    return false;
  }

  async watch() {
    const signal = this.shutdown.signal;
    while (!signal.aborted) {
      try {
        for await (const command of this.rpc.control.watchControls(
          { workerId: this.workerId },
          { signal },
        )) {
          const result = this.handle(command) ? "OK" : "IGNORED";
          await this.rpc.control.ackControl(
            { commandId: command.commandId, result },
            timeout(signal),
          );
        }
      } catch (error) {
        if (!signal.aborted) log("control.error", { message: failure(error).message });
      }
      if (!signal.aborted) await sleep(1000, undefined, { signal }).catch(() => {});
    }
  }

  async close() {
    this.shutdown.abort();
    await this.queue;
    const active = [...this.running.values()];
    for (const { turn } of active)
      turn.stop(new TurnError("WORKER_SHUTDOWN", "Worker shutting down", true));
    await Promise.all(active.map(({ done }) => done));
    try {
      await this.heartbeat();
    } finally {
      this.rpc.close();
    }
  }
}
