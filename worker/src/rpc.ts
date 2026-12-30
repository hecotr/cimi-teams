import { readFile } from "node:fs/promises";
import { setTimeout as sleep } from "node:timers/promises";
import { ClientError, createChannel, createClientFactory, Metadata, Status } from "nice-grpc";
import { TurnError } from "./driver.js";
import {
  ActivationServiceDefinition,
  ContextServiceDefinition,
  ControlServiceDefinition,
  ExecutionContextServiceDefinition,
  MailboxServiceDefinition,
  PermissionServiceDefinition,
  ReconcileServiceDefinition,
} from "./generated/cimi/teams/worker/v1/worker.js";

export function connect(address: string, env: NodeJS.ProcessEnv = {}) {
  const channel = createChannel(address);
  const { TEAMS_WORKER_TOKEN_FILE: file, TEAMS_WORKER_TOKEN: fixed } = env;
  const client = createClientFactory().use(async function* authorize(call, options) {
    if (file !== undefined || fixed !== undefined) {
      const token = (file !== undefined ? await readFile(file, "utf8") : fixed)?.trim();
      if (!token || /[^\x21-\x7E]/.test(token)) throw new Error("Invalid worker token");
      options = {
        ...options,
        metadata: new Metadata(options.metadata).set("authorization", `Bearer ${token}`),
      };
    }
    return yield* call.next(call.request, options);
  });
  return {
    mailbox: client.create(MailboxServiceDefinition, channel),
    activation: client.create(ActivationServiceDefinition, channel),
    context: client.create(ContextServiceDefinition, channel),
    execution: client.create(ExecutionContextServiceDefinition, channel),
    permission: client.create(PermissionServiceDefinition, channel),
    control: client.create(ControlServiceDefinition, channel),
    reconcile: client.create(ReconcileServiceDefinition, channel),
    close: () => channel.close(),
  };
}
export type Rpc = ReturnType<typeof connect>;

export function timeout(signal?: AbortSignal) {
  const timer = AbortSignal.timeout(5000);
  return { signal: signal ? AbortSignal.any([timer, signal]) : timer };
}

export function failure(error: unknown) {
  if (error instanceof TurnError) return error;
  if (error instanceof ClientError) {
    const code = /^\[([A-Z]+_\d+)\]/.exec(error.details)?.[1] ?? Status[error.code];
    return new TurnError(
      code,
      error.details,
      [Status.UNAVAILABLE, Status.DEADLINE_EXCEEDED].includes(error.code),
    );
  }
  if (error instanceof Error && ["AbortError", "TimeoutError"].includes(error.name)) {
    return new TurnError("TIMEOUT", error.message, true);
  }
  return new TurnError(
    "DRIVER_FAILED",
    error instanceof Error ? error.message : "Execution failed",
  );
}

// Only replay idempotent operations. An uncertain ClaimBatch belongs to Java's reconciliation.
export async function retryTransport<T>(operation: () => Promise<T>) {
  for (let retry = 0; ; retry++) {
    try {
      return await operation();
    } catch (error) {
      if (retry === 2 || !failure(error).retryable) throw error;
      await sleep(200 * 2 ** retry);
    }
  }
}

export function log(event: string, fields: Record<string, unknown>) {
  process.stdout.write(`${JSON.stringify({ time: new Date(), event, ...fields })}\n`);
}
