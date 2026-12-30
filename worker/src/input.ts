import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { Ajv2020 } from "ajv/dist/2020.js";
import { fullFormats } from "ajv-formats/dist/formats.js";
import { z } from "zod";

const schema = new URL("../../contracts/events/mailbox-ready.schema.json", import.meta.url);
const ajv = new Ajv2020().addFormat("date-time", fullFormats["date-time"]);
const valid = ajv.compile<{ aggregateId: string; data: { memberSessionId: string } }>(
  JSON.parse(readFileSync(schema, "utf8")),
);

export function decodeWake(body: string): string | undefined {
  let event: unknown;
  try {
    event = JSON.parse(body);
  } catch {
    return;
  }
  // Java's EventEnvelope.of currently serializes these two fields differently.
  if (
    event &&
    typeof event === "object" &&
    !("type" in event) &&
    "eventType" in event &&
    "schemaVersion" in event &&
    event.schemaVersion === "1.0"
  ) {
    const { eventType, ...rest } = event;
    event = { ...rest, type: eventType, schemaVersion: 1 };
  }
  if (valid(event) && event.aggregateId === event.data.memberSessionId) {
    return event.data.memberSessionId;
  }
}

const address = z
  .string()
  .trim()
  .regex(/^(\[[\da-fA-F:]+\]|[\w.-]+):\d{1,5}$/)
  .refine((s) => {
    const port = Number(s.slice(s.lastIndexOf(":") + 1));
    return port > 0 && port <= 65535;
  });

export function readConfig(env: NodeJS.ProcessEnv) {
  return z
    .object({
      replica: z
        .string()
        .regex(/^[a-z0-9][a-z0-9-]{0,31}$/)
        .optional(),
      workerId: z.string().trim().min(1).max(128),
      grpc: address,
      brokers: z.array(address).min(1),
      driver: z.enum(["local", "teams", "acp"]),
      executable: z.string().trim().min(1),
    })
    .parse({
      replica: env.TEAMS_WORKER_REPLICA,
      workerId: env.TEAMS_WORKER_ID ?? `v5-${randomUUID()}`,
      grpc: env.TEAMS_GRPC_ADDRESS ?? "127.0.0.1:19090",
      brokers: (env.TEAMS_KAFKA_BOOTSTRAP ?? "127.0.0.1:19092").split(","),
      driver: env.TEAMS_WORKER_DRIVER ?? "local",
      executable: env.TEAMS_ACP_EXECUTABLE ?? "opencode",
    });
}
