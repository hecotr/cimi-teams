import assert from "node:assert/strict";
import { Readable, Writable } from "node:stream";
import {
  agent,
  ndJsonStream,
  PROTOCOL_VERSION,
  type RequestPermissionRequest,
} from "@agentclientprotocol/sdk";

const sessionId = "acp-fixture";
const mode = process.argv[2];
agent()
  .onRequest("initialize", ({ params }) => {
    assert.equal(params.protocolVersion, PROTOCOL_VERSION);
    return {
      protocolVersion: PROTOCOL_VERSION,
      agentCapabilities: { mcpCapabilities: { http: true } },
    };
  })
  .onRequest("session/new", ({ params }) => {
    assert.equal(params.cwd, process.cwd());
    assert.deepEqual(params.mcpServers, [
      {
        type: "http",
        name: "teams",
        url: "http://127.0.0.1/mcp",
        headers: [{ name: "Authorization", value: "Bearer fixture-mcp" }],
      },
    ]);
    return { sessionId };
  })
  .onRequest("session/prompt", async ({ params, client }) => {
    assert.equal(params.sessionId, sessionId);
    assert.equal(params._meta?.requestId, "req");
    assert.match(JSON.stringify(params.prompt), /上周华东退货率/);
    assert.doesNotMatch(JSON.stringify(params.prompt), /fixture-mcp/);
    if (mode === "disconnect") process.exit(9);
    if (mode === "refusal") return { stopReason: "refusal" };
    const call = {
      toolCallId: "tool",
      kind: "read",
      title: "Read example",
      rawInput: { path: "/reports/today?token=fixture-private" },
    } as const;
    await client.notify("session/update", {
      sessionId,
      update: { sessionUpdate: "tool_call", ...call },
    });
    const result = await client.request("session/request_permission", {
      sessionId,
      toolCall: call,
      options: [
        { optionId: "one", kind: "allow_once", name: "Allow once" },
        { optionId: "deny", kind: "reject_once", name: "Reject once" },
      ],
    } satisfies RequestPermissionRequest);
    assert.deepEqual(result, { outcome: { outcome: "selected", optionId: "one" } });
    await client.notify("session/update", {
      sessionId,
      update: { sessionUpdate: "tool_call_update", toolCallId: "tool", status: "completed" },
    });
    await client.notify("session/update", {
      sessionId,
      update: {
        sessionUpdate: "agent_message_chunk",
        content: { type: "text", text: "ACP response" },
      },
    });
    return { stopReason: "end_turn" };
  })
  .connect(ndJsonStream(Writable.toWeb(process.stdout), Readable.toWeb(process.stdin)));
