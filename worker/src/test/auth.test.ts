import assert from "node:assert/strict";
import { mkdtemp, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { test } from "node:test";
import { generateKeyPair, jwtVerify, SignJWT } from "jose";
import { ClientError, createServer, type Metadata, ServerError, Status } from "nice-grpc";
import {
  ActivationServiceDefinition,
  ControlServiceDefinition,
  ReconcileServiceDefinition,
} from "../generated/cimi/teams/worker/v1/worker.js";
import { connect } from "../rpc.js";

test("RPC calls carry a valid worker JWT after file rotation, including both stream directions", async (t) => {
  const dir = await mkdtemp(join(process.cwd(), ".worker-auth-test-"));
  const file = join(dir, "fixture");
  const server = createServer();
  const { privateKey, publicKey } = await generateKeyPair("RS256");
  const token = (id: string) =>
    new SignJWT({ scope: "teams.worker", actor_type: "AGENT" })
      .setProtectedHeader({ alg: "RS256", typ: "JWT" })
      .setSubject("cimi-dispatch")
      .setExpirationTime("90s")
      .setJti(id)
      .sign(privateKey);
  const auth: (string | undefined)[] = [];
  async function authenticate(metadata: Metadata) {
    const bearer = metadata.get("authorization");
    if (!bearer?.startsWith("Bearer "))
      throw new ServerError(Status.UNAUTHENTICATED, "missing worker JWT");
    const { payload } = await jwtVerify(bearer.slice(7), publicKey, {
      algorithms: ["RS256"],
      subject: "cimi-dispatch",
    });
    assert.equal(payload.scope, "teams.worker");
    assert.equal(payload.actor_type, "AGENT");
    auth.push(payload.jti);
  }
  server.add(ReconcileServiceDefinition, {
    async reportAlive(_, { metadata }) {
      await authenticate(metadata);
      return {};
    },
  });
  server.add(ControlServiceDefinition, {
    async *watchControls(_, { metadata }) {
      await authenticate(metadata);
      yield { type: "CANCEL_ACTIVATION" };
    },
    async ackControl() {
      return {};
    },
  });
  server.add(ActivationServiceDefinition, {
    async report() {
      return {};
    },
    async completeTurn() {
      return {};
    },
    async streamProgress(events, { metadata }) {
      await authenticate(metadata);
      for await (const event of events) return { lastAcceptedSeq: event.seq };
      return {};
    },
  });
  const port = await server.listen("127.0.0.1:0");
  const addr = `127.0.0.1:${port}`;
  const unsigned = connect(addr);
  const fixed = connect(addr, { TEAMS_WORKER_TOKEN: await token("static") });
  const rpc = connect(addr, { TEAMS_WORKER_TOKEN_FILE: file, TEAMS_WORKER_TOKEN: "unused" });
  t.after(async () => {
    unsigned.close();
    fixed.close();
    rpc.close();
    server.forceShutdown();
    await rm(dir, { recursive: true });
  });
  await assert.rejects(
    unsigned.reconcile.reportAlive({}),
    (error) => error instanceof ClientError && error.code === Status.UNAUTHENTICATED,
  );
  await fixed.reconcile.reportAlive({});
  await writeFile(file, await token("first"));
  await rpc.reconcile.reportAlive({});
  await writeFile(file, await token("second"));
  for await (const command of rpc.control.watchControls({}))
    assert.equal(command.type, "CANCEL_ACTIVATION");
  await writeFile(file, await token("third"));
  await rpc.activation.streamProgress(
    (async function* () {
      yield { seq: 1n };
    })(),
  );
  await writeFile(file, "");
  await assert.rejects(rpc.reconcile.reportAlive({}), /Invalid worker token/);
  assert.deepEqual(auth, ["static", "first", "second", "third"]);
});
