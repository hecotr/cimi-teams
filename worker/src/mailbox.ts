import { setTimeout as sleep } from "node:timers/promises";
import kafka, { type Consumer } from "kafkajs";
import { log } from "./rpc.js";

export async function subscribe(consumer: Pick<Consumer, "subscribe">, fromBeginning = true) {
  // During automatic topic creation the first metadata read can race leader election.
  for (let retry = 0; ; retry++) {
    try {
      await consumer.subscribe({ topic: "teams.mailbox", fromBeginning });
      return;
    } catch (error) {
      const cause = error instanceof kafka.KafkaJSNumberOfRetriesExceeded ? error.cause : error;
      if (!(cause instanceof kafka.KafkaJSError && cause.retriable) || retry === 5) throw error;
      log("wake.retry", { retry: retry + 1, message: cause.message });
      await sleep(250 * 2 ** retry);
    }
  }
}
