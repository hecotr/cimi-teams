import { writeFile } from "node:fs/promises";
import { Kafka, logLevel } from "kafkajs";
import { acpDriver } from "./acp.js";
import { Dispatch } from "./dispatch.js";
import { decodeWake, readConfig } from "./input.js";
import { localDriver, teamsDriver } from "./local.js";
import { subscribe } from "./mailbox.js";
import { connect, failure, log } from "./rpc.js";

async function main() {
  const config = readConfig(process.env);
  const { workerId, brokers, grpc } = config;
  const driver =
    config.driver === "acp"
      ? acpDriver(config.executable)
      : config.driver === "teams"
        ? teamsDriver
        : localDriver;
  const dispatch = new Dispatch(connect(grpc, process.env), workerId, driver);
  const kafka = new Kafka({ clientId: workerId, brokers, logLevel: logLevel.ERROR });
  // A single-partition installation can opt into independent consumers. The database
  // arbitrates the duplicated wakes. A new replica needs only new wakes and READY scans.
  const groupId = config.replica
    ? `cimi-teams-replica-${config.replica}`
    : "cimi-teams-dispatch-v1";
  const consumer = kafka.consumer({ groupId });
  const stopped = new Promise<void>((resolve, reject) => {
    process.once("SIGTERM", resolve);
    process.once("SIGINT", resolve);
    consumer.on(consumer.events.CRASH, ({ payload }) => {
      if (!payload.restart) reject(payload.error);
    });
  });
  const watch = dispatch.watch();
  const heartbeat = async () => {
    await dispatch.heartbeat();
    const file = process.env.TEAMS_WORKER_HEARTBEAT_FILE;
    if (file) await writeFile(file, String(Date.now()), { mode: 0o600 });
  };
  let timer: NodeJS.Timeout | undefined;
  try {
    await heartbeat();
    timer = setInterval(() => {
      heartbeat().catch((error) => log("heartbeat.error", { message: failure(error).message }));
    }, 10000);
    await consumer.connect();
    await subscribe(consumer, !config.replica);
    consumer.on(consumer.events.GROUP_JOIN, () =>
      log("worker.ready", { workerId, driver: config.driver, brokers, grpc }),
    );
    await consumer.run({
      eachMessage: async ({ message, partition }) => {
        const memberSessionId = decodeWake(message.value?.toString("utf8") ?? "");
        if (!memberSessionId || (message.key && message.key.toString() !== memberSessionId)) {
          log("wake.invalid", { partition, offset: message.offset });
          return;
        }
        // Java persists the claim. A long permission wait must not block other sessions.
        await dispatch.wake(memberSessionId);
      },
    });
    await stopped;
  } finally {
    clearInterval(timer);
    await Promise.all([consumer.disconnect(), dispatch.close(), watch]);
  }
}
main().catch((error) => {
  log("worker.stopped", { message: failure(error).message });
  process.exitCode = 1;
});
