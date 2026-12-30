import type {
  ActivationContext,
  IssueMcpCredentialResponse,
  MemberSessionInfo,
  ProgressEvent,
  RequestPermissionRequest,
  Usage,
} from "./generated/cimi/teams/worker/v1/worker.js";

export interface TurnInput {
  activationId: string;
  requestId: string;
  session: MemberSessionInfo;
  context: ActivationContext;
  signal: AbortSignal;
  ready(providerSessionId: string): Promise<void>;
  emit(event: NonNullable<ProgressEvent["event"]>): void;
  permission(
    request: Omit<RequestPermissionRequest, "activationId" | "fencingToken">,
  ): Promise<string>;
  issueMcpCredential(): Promise<IssueMcpCredentialResponse>;
}

export type ExecutionDriver = {
  kind: "local" | "teams" | "acp";
  execute(
    input: TurnInput,
  ): Promise<Pick<Usage, "model" | "inputTokens" | "outputTokens" | "cachedTokens">>;
};

export class TurnError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly retryable = false,
    readonly stopReason = "refusal",
  ) {
    super(message);
  }
}
