import assert from "node:assert/strict";
import { test } from "node:test";
import kafka from "kafkajs";
import { subscribe } from "../mailbox.js";

test("a first Kafka metadata miss retries the mailbox subscription without admin privileges", async () => {
  let attempts = 0;
  await subscribe({
    async subscribe(options) {
      assert.deepEqual(options, { topic: "teams.mailbox", fromBeginning: true });
      if (++attempts === 1)
        throw new kafka.KafkaJSError("This server does not host this topic-partition");
    },
  });
  assert.equal(attempts, 2);
});

test("authorization failures do not get retried", async () => {
  let attempts = 0;
  await assert.rejects(
    subscribe({
      async subscribe() {
        attempts++;
        throw new kafka.KafkaJSNonRetriableError("access denied");
      },
    }),
    kafka.KafkaJSNonRetriableError,
  );
  assert.equal(attempts, 1);
});
