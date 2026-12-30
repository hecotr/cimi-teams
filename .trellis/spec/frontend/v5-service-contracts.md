# V5 service contracts

## 1. Scope and trigger

Use this guide when changing workbench restoration, conversations, approvals, files, scheduling or dispatch under `prototype/cimi-teams-v5/src/live`, the Java controller, or the Worker. The offline review and connected app share the React sources. Keep the checked-in `dist/index.html` as the reference. Build test output under `test-results/offline`.

## 2. Signatures

- `api(path, {method, body, signal, headers, binary})` targets same-origin `/api/v1`. Paths start with a slash. Success returns the envelope's data or a Blob for a binary response. Service errors carry status, code and traceId.
- `GET|PUT /me/workbench/views?projectId={projectId}` reads or updates user sections in one project. Omit projectId for global preferences. Sending `{"DRAFTS":{"version":3,"content":{"drafts":{}}}}` returns `{"DRAFTS":4}` as data.
- `POST /conversations/{id}/messages` and `POST /conversations/{id}/messages:withFiles` share clientMsgId semantics. The second includes uploads. Download by the service's message ID and attachment index.
- `GET|POST /tasks/{id}/execution-plan` reads or writes the shared proposal. Submit version, level, scope, reason, nodes and submit. Read back `GET /tasks/{id}/graph` and the fixed version list from `GET /tasks/{id}/acceptance-records`.
- `POST /projects/{projectId}/routines/{id}/runs` takes version, kind, eventId and, where relevant, signal or value. Preserve the original eventId on retry.
- `GET /projects/{project}/dispatch` returns limits, usage, the wait count and the caller's management permission. Only workspace owners and admins see queued item details. `PUT` uses the limits version with period (`TOTAL`, `DAY`, `MONTH`), concurrency, turns, activeMs and tokens. A null limit leaves that dimension unrestricted.
- `POST /projects/{project}/dispatch/queue/{item}:cancel` takes the queued item's own `version`. A stale update or cancellation returns `COMMON_4090`. Refresh before asking for confirmation again.

## 3. Contracts

Build the connected app with `VITE_CIMI_LIVE=1`. Reserve `VITE_CIMI_SEED=1` for the loopback development gateway. The gateway issues short-lived development credentials. The browser stores the local account choice per tab. Use the ID from `/me` for account isolation. The UI's me key is relative to that identity. Keep project, team, member, conversation, task and version IDs distinct. Java checks membership on each authorized operation.

Load the directory and personal views, reconcile with authoritative tasks, messages and versions, then call `rememberWorkbench`. Only locally changed sections need saving. A pending draft can be restored only for the same account, project and base revision. Read membership, approvals, task graphs, message text and artifacts through their respective domain APIs. Match an execution's final message to its triggering message, task and executing member.

## 4. Validation and error matrix

| Condition | Expected behavior |
| --- | --- |
| 401 | Prompt for reauthentication and retain the failed state. |
| 403 or 404 | Drop inaccessible conversation history. Do not restore its body from a cached personal view. |
| 409 | Ask the user to refresh and reconcile. Never overwrite with a stale revision. A direct start before approval must also fail. |
| Network failure | Keep the unsaved indicator. Retry on reconnect and restore matching pending drafts on reload. |
| Sent message, no final reply | Preserve its server ID. Allow further waiting. Reuse clientMsgId on retry. |
| Page reload before the pending send is saved | Match by conversation and the sender's `clientMessageIds[messageId]` receipt. Keep separate sends of identical content distinct. Other members cannot see these receipts. |
| Consecutive items in one session have different task dependencies | Evaluate eligibility per item. Continue past blocked pages. A dependent item must never block its own prerequisite. |
| Paused rule, cancelled task or mismatched signal | Reject the trigger and check that neither task nor run counts increased. |

## 5. Good, base and bad cases

- Good case. Two accounts exchange attachments in the same default channel. A plain query produces a traceable reply without creating a task.
- Boundary case. An approver may lack the permission to split tasks. Java rechecks the proposer's authorization inside the approval transaction and dispatches the agreed graph. A new request after rejection gets a new to-do.
- Bad case. An unauthorized account cannot read version content by direct URL. Collaborators observe approval progress through the shared plan. Only authorized reviewers may read the personal to-do.

## 6. Required tests

From the frontend directory run `npm run test:prototype`, `npm run test:business`, `npm run test:session` and `npm run test:runtime`. The connected checks require a dedicated local database and the V5 launcher. Verify text and geometry, both users' views, artifact bytes, denied operations, task terminal states, duplicate submissions and DONE acknowledgments. The scheduled check waits for a real minute boundary. Restart the stack and run `npm run test:readback -- <batch>`. For Java edits run `./mvnw verify` on JDK 17.

## 7. Wrong vs correct

Taking the newest Bot reply as the answer to the current question can mix up concurrent requests. Instead, read the execution identified by the reply's activationId. Check that a triggerRefId in its triggers points to the sent message's service ID. Preserve execution or authorization errors in the connected UI. Never substitute a sample reply on failure.
