import assert from "node:assert/strict";
import { execFile, spawn } from "node:child_process";
import { once } from "node:events";
import { createServer } from "node:net";
import { test } from "node:test";
import { setTimeout as sleep } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { Kafka, logLevel, Partitioners } from "kafkajs";
import { fixture, memberSessionId } from "./fixture.js";

const execute = promisify(execFile);

test("cold broker creates the topic, the compiled CLI consumes one Java wake and stops", async (t) => {
  const { address, received } = await fixture(t);
  const socket = createServer().listen(0, "127.0.0.1");
  await once(socket, "listening");
  const endpoint = socket.address();
  assert.ok(endpoint && typeof endpoint === "object");
  const broker = `127.0.0.1:${endpoint.port}`;
  socket.close();
  const { stdout } = await execute("docker", [
    "run",
    "--rm",
    "-d",
    "--pull=never",
    "-p",
    `${broker}:9092`,
    "-e",
    "KAFKA_NODE_ID=1",
    "-e",
    "KAFKA_PROCESS_ROLES=broker,controller",
    "-e",
    "KAFKA_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093",
    "-e",
    `KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://${broker}`,
    "-e",
    "KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER",
    "-e",
    "KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT",
    "-e",
    "KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093",
    "-e",
    "KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1",
    "-e",
    "KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0",
    "apache/kafka:3.9.1",
  ]);
  const container = stdout.trim();
  t.after(async () => {
    await execute("docker", ["stop", "-t", "3", container]);
  });
  for (let i = 0; i < 60; i++) {
    const logs = await execute("docker", ["logs", container]);
    if (logs.stdout.includes("Kafka Server started")) break;
    await sleep(500);
  }
  const child = spawn(process.execPath, [fileURLToPath(new URL("../main.js", import.meta.url))], {
    cwd: new URL("../../../", import.meta.url),
    env: { TEAMS_KAFKA_BOOTSTRAP: broker, TEAMS_GRPC_ADDRESS: address },
  });
  const closed = once(child, "close");
  const producer = new Kafka({ brokers: [broker], logLevel: logLevel.ERROR }).producer({
    createPartitioner: Partitioners.DefaultPartitioner,
  });
  let output = "";
  for (const stream of [child.stdout, child.stderr])
    stream.on("data", (data) => {
      output += data;
    });
  async function waitFor(event: string) {
    for (let i = 0; i < 200; i++) {
      if (output.includes(event)) return;
      if (child.exitCode !== null) break;
      await sleep(100);
    }
    assert.fail(`Missing ${event}\n${output}`);
  }
  try {
    await waitFor("worker.ready");
    await producer.connect();
    const value = JSON.stringify({
      eventId: "f".repeat(32),
      eventType: "mailbox.ready",
      schemaVersion: "1.0",
      occurredAt: new Date().toISOString(),
      aggregateId: memberSessionId,
      aggregateType: "MEMBER_SESSION",
      data: {
        memberSessionId,
        teamId: "e".repeat(32),
        providerCode: "OPENCODE_ACP",
        readyCount: 1,
        topPriority: 3,
      },
    });
    await producer.send({
      topic: "teams.mailbox",
      messages: [
        { key: memberSessionId, value: "{" },
        { key: memberSessionId, value },
      ],
    });
    await waitFor("turn.acked");
    assert.match(output, /wake.invalid/);
    assert.equal(received.claims.length, 1);
    assert.match(received.completions[0]?.finalText ?? "", /4\.2%/);
    assert.equal(received.acks[0]?.acks[0]?.result, "DONE");
    child.kill("SIGTERM");
    assert.equal((await closed)[0], 0, output);
  } finally {
    await producer.disconnect();
    if (child.exitCode === null && child.signalCode === null) child.kill("SIGKILL");
  }
});
