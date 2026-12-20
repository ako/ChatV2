# Build brief: real A2A in ChatV2 (ServiceDeskCopilot)

Repository: https://github.com/ako/ChatV2 · Written against commit `c17947a` (17 Dec 2026) and A2A specification 1.0. Checked against the code and the specification in December 2026.

## Goal

An agent from another vendor finds an agent in the Mendix app, gives it a task and gets the result, over the standard A2A protocol. The Mendix assistant can do the same with an agent from another vendor. Staff see every task in one place.

The Kafka agent bus stays. A2A over HTTP comes next to it, and both use the same task administration.

## Starting point

| We have | We miss for A2A |
|---|---|
| `AgentTask`: task ID (`String(36)`), context ID, sender, recipient, question, answer, status (submitted, working, completed, failed) | Message history, artifacts, caller identity, the states input required, auth required, canceled and rejected, and room for task IDs that other servers make |
| `AgentCard` entity: name, description, skills as one text | A published card with endpoint, version, capabilities, security and structured skills |
| `ask_agent` tool, through `JA_AgentBus_Ask`, over Kafka only; `AgentCard.IsLocal` tells local agents from agents on the bus | A choice of route per agent: local, Kafka or A2A |
| CatalogAgent answers tasks, with read-only catalog tools | An HTTP endpoint that gives it tasks |
| OAuth 2.0 for the MCP server: `MCP_Authenticate_OAuth`, Keycloak, token introspection. Keycloak is not started by `tools/start-helpers.sh`; the data lake's issuer (used for sign-in) has no introspection endpoint | The same check on the A2A endpoint, with its own audience and scope |
| **Agent bus** page with all tasks | The route and the caller of each task |

`docs/architecture.html` states it correctly today: the messages have the shape of A2A, but there is no JSON-RPC endpoint and no published agent card URL.

## Phase 0: technical check (do this first)

Answer two questions before you build:

1. **Can the official Java SDK run inside the Mendix runtime?** Look at [a2a-java](https://github.com/a2aproject/a2a-java) 1.x. Check its dependencies against the JARs in `userlib` and `vendorlib`, and check if its server part works without its reference server.
   - If yes, use it for the data model, the JSON and the client.
   - If no, write a small JSON-RPC handler in Java for the methods in phase 1. Do not change the app to fit the SDK.
2. **Can the app serve `/.well-known/agent-card.json` at the root of the host?** The MCP server module registers its path with `Core.addRequestHandler`. Check if the same works for this path, locally and behind the ingress.

Also ask the Agents Kit team if A2A is planned. A quick search of the Mendix docs found MCP modules, but nothing on A2A.

**Done when:** both answers are in `FINDINGS.md`, with the choice and the reason.

## Phase 1: other agents can call CatalogAgent

Start with CatalogAgent, because its tools only read the product catalog. Do not expose SupportAgent in this phase. It can reach customer data.

**Agent card** at `/.well-known/agent-card.json`:
- Name, description, version, and one `supportedInterfaces` entry: the endpoint URL, `JSONRPC`, protocol version `1.0`.
- Skills as a list, each with an ID, name, description, tags and examples. For example: compatibility, mount points and sizes, known issues and recalls.
- Capabilities: `streaming`, `pushNotifications` and `extendedAgentCard` are all `false` in this phase.
- The security scheme that the endpoint uses.
- Build the card from the `AgentCard` entity, so that the page and the published card cannot differ.

**Endpoint**, JSON-RPC 2.0 over HTTP:

| Method | Behavior |
|---|---|
| `SendMessage` | Creates a task and runs the agent. By default it waits until the task is finished or needs input. With `returnImmediately: true` it returns the task at once. |
| `GetTask` | Returns the current task, with its status and artifacts |
| `ListTasks` | Returns only the tasks of the caller, in pages |
| `CancelTask` | Cancels a running task. An answer that arrives later is ignored. |

Rules from the specification that are easy to miss:
- The server makes the task ID. A task ID in a new message must refer to an existing task.
- The server returns a context ID when the caller sends none. The specification allows this (MAY); we always do it, so that a follow-up can join the conversation.
- The answer is an artifact on the task, not a status text.
- Read the `A2A-Version` header. An empty value means 0.3. Return `VersionNotSupportedError` (`-32009`) for a version that we do not support.
- Use the A2A error codes: `TaskNotFoundError` is `-32001`, `TaskNotCancelableError` is `-32002`, `PushNotificationNotSupportedError` is `-32003`, `UnsupportedOperationError` is `-32004`.
- A task of another caller gives "not found", not "not allowed". The specification says a server must not reveal that the task exists, and should not tell the two apart; we choose "not found".

**Security:**
- Every call to the endpoint needs an OAuth bearer token. Reuse the pattern of `MCP_Authenticate_OAuth`, with a separate audience and a scope such as `a2a:tasks`. The agent card itself is public.
- This needs Keycloak running: it is not part of `tools/start-helpers.sh`, and the data lake's issuer cannot replace it, because the check calls token introspection (RFC 7662), which the lake does not offer. Add Keycloak to the start script, or document how to start it, as part of this phase.
- Give each outside agent its own client in Keycloak. Store the client ID on the task.
- Set a limit per caller for running tasks and message size, because each task costs model tokens.

**Done when:**
- The official [test kit](https://github.com/a2aproject/a2a-tck) passes with `--transport jsonrpc --level must`. The kit has no "mandatory" category: it runs by requirement level, where MUST tests fail hard, SHOULD tests are reported as expected failures, and MAY tests are skipped unless the card declares the feature. Write the result, and every SHOULD failure and skipped test, in `FINDINGS.md`.
- A call without a token gets 401. Caller A cannot see a task of caller B.
- A client that we did not write gets a correct answer to "Does the SSP-31 seat post fit the EB-200?".

## Phase 2: the assistant calls an agent of another vendor

- An administrator adds an outside agent by its card URL. The app reads the card, shows it, and stores it after approval.
- Add a route to `AgentCard`: local, Kafka or A2A. It replaces `IsLocal`; migrate the existing cards. `ask_agent` uses the route of the agent. The assistant does not need to know which one it is.
- Widen `AgentTask.TaskId` and `ContextId`. They are `String(36)`, which fits our own UUIDs, but an outside server makes its own IDs, and the specification does not limit their length.
- Fetch cards only from hosts on an allowlist, over HTTPS (localhost is allowed for development). Otherwise the card URL is a way into the internal network.
- Store the credentials for outside agents encrypted, with the Encryption module.
- Treat the answer of an outside agent as untrusted text. It can inform the assistant. It must not start an action without the normal confirmation of the user.
- If the agent does not answer in time, send `CancelTask` and tell the user.

**The outside agent:** use an agent with a real model, built with another framework and the SDK of that framework or the official A2A SDK. Start with one from [a2a-samples](https://github.com/a2aproject/a2a-samples). An agent that we write ourselves from the specification does not prove interoperability.

**Done when:** a user asks one question in the chat, and the answer uses both CatalogAgent and the outside agent.

## Phase 3: conversations and approval

These are two different things in A2A. Keep them apart:

1. **The agent needs an answer from the caller.** The task goes to `TASK_STATE_INPUT_REQUIRED`, with the question in the status message. The caller sends a new message with the same task ID, and the task continues.
2. **A person on our side must approve.** The task stays in `TASK_STATE_WORKING` while a Mendix workflow waits for the employee. The caller follows it with `GetTask`.

Map the outcomes to states with care. `TASK_STATE_REJECTED` means that the agent refuses to do the task, for example a caller without the right to return this order. A return that is checked and **declined** is a task that was done: it ends as `TASK_STATE_COMPLETED`, with the decision and the reason in the artifact. Today the workflow has no step where an employee refuses the task itself: the user task `ApproveReply` has only the outcomes *Send* and *Rewrite the reply*.

Build:
- Save the messages of a task, so that a follow-up message has the history.
- Use the context ID for the conversation. Today `ask_agent` sends an empty context ID, and `AgentBus.java` then starts a new context for each question.
- Add one skill that changes something: "request a return". It starts the existing `WF_ReturnRequest`, and an employee approves it. Give it a separate scope, so a catalog caller cannot use it.
- **Decide first whose orders a caller may return.** A return belongs to a customer's order, but an A2A caller is an OAuth client, not a signed-in customer. The project's rule is that order data reaches an AI only through tools that check the user (`GetOrderProducts`, `GetOrderStatus`). Without a rule here, the skill can return any customer's order. Options: link each client to one customer account and accept only that customer's orders, or require a token issued to the customer. Write the choice in `docs/brain/` before building the skill.
- The A2A task ends when an employee approves the reply to the customer: the outcome *Send* of the user task `ApproveReply`. (Counting steps is ambiguous, because the review task `ReviewReturn` only runs when the eligibility check needs review.) The artifact has the decision and the reply. The later steps, such as the arrival of the parcel, are not part of the task.
- For this skill the caller uses `returnImmediately: true` and then `GetTask`. Without it, `SendMessage` must wait until the task ends, and a person can take hours. Write this in the description of the skill.

**Done when:** an outside agent requests a return without the reason, gets a question, answers it, and sees the task finish after an employee approves.

## Phase 4: visible in the demo

- Rename the **Agent bus** page to **Agent tasks**. Show the route (A2A or Kafka), the caller, the status, the messages, the approver and the duration.
- Streaming: `SendStreamingMessage` and `SubscribeToTask`, with server-sent events. Then set `streaming` to `true` in the card.
- Structured results: a data part next to the text, for example a list of SKUs with "fits" and the reason.

## Kafka side (separate work)

- Write an outside agent with a normal Kafka client. Today `ask.py` and `fit_agent.py` use the MCP tools of duckgraphlake, which other brokers do not have.
- Test against a standard Kafka broker with TLS and authentication.
- Remove the limit of 200 characters per text field, when ako/mxcli#2490 is solved.
- Fix messages in parts that arrive in another order. `SUB_AgentBus_OnMessage` handles a message only when its last part arrives. If that part comes before an earlier one, the joined text is empty, and the message is lost: the earlier part arrives later and is never handled.
- The sender on the bus is a name in the message. Decide how the app checks who sent it.
- Do not call this "A2A over Kafka" in demos. A2A allows custom bindings, but they must define how every A2A error maps, and should be named by a URI in `protocolBinding`; ours does neither. "A2A-shaped messages over Kafka" is correct.

## Not in scope

- gRPC and HTTP+JSON bindings, push notifications, signed cards, the extended card.
- A general A2A module for the Marketplace. Keep the code in one folder, so that this stays possible.

## Demo script (about 3 minutes)

1. Open the agent card in a browser. "Any A2A agent can find this."
2. An outside agent asks CatalogAgent a question. Show the task in **Agent tasks**.
3. A user asks the assistant a question that needs the outside agent. Show the answer and the route.
4. The outside agent requests a return. It gets a question, answers it, and an employee approves.
5. Show the same page with a Kafka task next to the A2A tasks. "Two routes, one overview."

## Working rules in the repository

- New scripts: `mdlsource/31-a2a.mdl` (and `31b-…`), each starting with `mdl 1;`. Run each script twice. The second run must change nothing.
- Make a slice with `docs/brain/plan/a2a.md`.
- Run all gates from `CLAUDE.md` and report each result. Add `tests/13-a2a.test.mdl`, and put tests that use a model in `tests-live/`.
- Update the README, `docs/architecture.html` and `FINDINGS.md` per phase. Use the word "A2A" without "shaped" only after phase 1 passes the test kit.
- The repository is public. Do not add names of customers, tenders or internal plans.

## Open questions

- Does the demo need support for A2A 0.3 as well? Some agents in the market may still use it. If we use a2a-java 1.x, its `compat-0.3` modules make this cheap; with our own handler it is extra work.
- One card per host is enough for one agent. How do we publish a second agent: an own path per agent, or one agent that routes?
- Which outside agent do we use in the demo, and where does it run?

## Order

Phases 0–2 make it a real A2A demo. Phase 3 shows what Mendix adds: workflow and human approval. Phase 4 and the Kafka side can follow separately.
