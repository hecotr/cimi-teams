import { spawn } from "node:child_process";
import { once } from "node:events";
import { isAbsolute } from "node:path";
import { Readable, Writable } from "node:stream";
import {
  client,
  ndJsonStream,
  PROTOCOL_VERSION,
  type PromptRequest,
  type RequestPermissionRequest,
  type RequestPermissionResponse,
  type SessionUpdate,
  type ToolCallUpdate,
} from "@agentclientprotocol/sdk";
import { type ExecutionDriver, TurnError, type TurnInput } from "./driver.js";

function prompt(input: TurnInput): PromptRequest["prompt"] {
  const { collabSpec, memberRole, latestSummary, ...delta } = input.context;
  const serialize = (data: unknown) =>
    JSON.stringify(data, (_, v) => (typeof v === "bigint" ? String(v) : v));
  return [
    input.session.agentConfig?.instructions,
    "通过已授权的 Teams MCP 工具操作协作记录。仅处理本轮触发项，区分已完成事项、建议和未验证信息。",
    serialize({ collabSpec, memberRole }),
    latestSummary?.summaryText,
    serialize(delta),
  ]
    .filter((text): text is string => Boolean(text))
    .map((text) => ({ type: "text", text }));
}

function redact(value: string) {
  return value
    .replace(
      /(bearer\s+|(?:password|secret|token|api[_-]?key)\s*[=:]\s*)[^\s,;]+/gi,
      "$1[redacted]",
    )
    .slice(0, 256);
}

function toolKind(tool: ToolCallUpdate) {
  return tool.kind === "execute"
    ? "bash"
    : tool.kind === "fetch"
      ? "webfetch"
      : (tool.kind ?? "other");
}

async function requestPermission(
  input: TurnInput,
  request: RequestPermissionRequest,
): Promise<RequestPermissionResponse> {
  const { toolCall, options } = request;
  const raw = toolCall.rawInput;
  const title = redact(toolCall.title || toolCall.name || toolKind(toolCall));
  let target = title;
  if (typeof raw === "object" && raw) {
    if ("command" in raw && typeof raw.command === "string") target = raw.command;
    else if ("path" in raw && typeof raw.path === "string") target = raw.path;
  }
  const decision = await input.permission({
    toolCallId: toolCall.toolCallId,
    toolKind: toolKind(toolCall),
    title,
    argsDigest: redact(target),
    offeredOptions: options.map((o) => o.kind.toUpperCase()),
    rulePatternHint: "",
  });
  const option = options.find((o) => o.kind.toUpperCase() === decision);
  return option && !input.signal.aborted
    ? { outcome: { outcome: "selected", optionId: option.optionId } }
    : { outcome: { outcome: "cancelled" } };
}

function progress(input: TurnInput, update: SessionUpdate) {
  switch (update.sessionUpdate) {
    case "agent_message_chunk":
      if (update.content.type === "text")
        input.emit({ $case: "textDelta", value: { text: update.content.text } });
      break;
    case "tool_call":
    case "tool_call_update":
      input.emit({
        $case: update.sessionUpdate === "tool_call" ? "toolStart" : "toolUpdate",
        value: {
          toolCallId: update.toolCallId,
          kind: toolKind(update),
          title: redact(update.title ?? ""),
          status: update.status ?? "in_progress",
          summary: "",
        },
      });
      break;
    case "plan":
      input.emit({ $case: "plan", value: { entries: update.entries } });
      break;
  }
}

export function acpDriver(executable: string, args = ["acp"]): ExecutionDriver {
  return {
    kind: "acp",
    async execute(input) {
      const { session, signal } = input;
      const cwd = session.workspaceRootPath;
      if (session.providerCode !== "OPENCODE_ACP" || !isAbsolute(cwd) || cwd === "/") {
        throw new TurnError("ACP_CONFIGURATION", "Expected OPENCODE_ACP and a mounted workspace");
      }
      const model = session.agentConfig?.model || undefined;
      signal.throwIfAborted();
      const child = spawn(executable, args, {
        cwd,
        stdio: ["pipe", "pipe", "ignore"],
        shell: false,
        env: {
          PATH: process.env.PATH,
          LANG: process.env.LANG,
          OPENCODE_CONFIG_CONTENT: JSON.stringify({ model, permission: "ask" }),
        },
      });
      await once(child, "spawn").catch(() => {
        throw new TurnError(
          "ACP_START",
          "Cannot start the configured ACP executable in the workspace",
        );
      });
      const exited = once(child, "close");
      let sessionId = "";
      const connection = client()
        .onNotification("session/update", ({ params }) => {
          if (sessionId && params.sessionId === sessionId && !signal.aborted)
            progress(input, params.update);
        })
        .onRequest("session/request_permission", async ({ params }) => {
          if (!sessionId || params.sessionId !== sessionId)
            return { outcome: { outcome: "cancelled" } };
          return requestPermission(input, params);
        })
        .connect(ndJsonStream(Writable.toWeb(child.stdin), Readable.toWeb(child.stdout)));
      const { agent } = connection;
      const cancel = () => {
        if (sessionId) void agent.notify("session/cancel", { sessionId }).catch(() => {});
      };
      signal.addEventListener("abort", cancel, { once: true });
      try {
        signal.throwIfAborted();
        const setup = {
          cancellationSignal: AbortSignal.any([signal, AbortSignal.timeout(30000)]),
          stopWaitingOnCancel: true,
        };
        const hello = await agent.request(
          "initialize",
          { protocolVersion: PROTOCOL_VERSION, clientCapabilities: {} },
          setup,
        );
        if (
          hello.protocolVersion !== PROTOCOL_VERSION ||
          !hello.agentCapabilities?.mcpCapabilities?.http
        ) {
          throw new TurnError("ACP_CAPABILITIES", "ACP v1 with HTTP MCP is required");
        }
        const { mcpUrl, credential } = await input.issueMcpCredential();
        if (!mcpUrl || !credential) throw new TurnError("ACP_MCP", "Missing Teams MCP endpoint");
        const created = await agent.request(
          "session/new",
          {
            cwd,
            mcpServers: [
              {
                type: "http",
                name: "teams",
                url: mcpUrl,
                headers: [{ name: "Authorization", value: `Bearer ${credential}` }],
              },
            ],
          },
          setup,
        );
        sessionId = created.sessionId;
        if (!sessionId || sessionId.length > 128)
          throw new TurnError("ACP_SESSION", "Invalid ACP session ID");
        await input.ready(sessionId);
        const result = await agent.request(
          "session/prompt",
          {
            sessionId,
            prompt: prompt(input),
            _meta: { requestId: input.requestId },
          },
          { cancellationSignal: signal, stopWaitingOnCancel: true },
        );
        if (result.stopReason !== "end_turn") {
          throw new TurnError(
            result.stopReason.toUpperCase(),
            `ACP stopped with ${result.stopReason}`,
            false,
            result.stopReason,
          );
        }
        return { model: model ?? "opencode", inputTokens: 0n, outputTokens: 0n, cachedTokens: 0n };
      } catch (error) {
        if (error instanceof TurnError || !connection.signal.aborted) throw error;
        throw new TurnError("ACP_DISCONNECTED", "ACP disconnected before completion", true);
      } finally {
        signal.removeEventListener("abort", cancel);
        connection.close();
        if (child.exitCode === null && child.signalCode === null) child.kill("SIGTERM");
        const killer = setTimeout(() => child.kill("SIGKILL"), 1500);
        try {
          await exited;
        } finally {
          clearTimeout(killer);
        }
      }
    },
  };
}
