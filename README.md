# ServiceDeskCopilot

A demo Mendix app to try out the **agent and chat features of Mendix 11.16** (Agents Kit 2),
built with [mxcli](https://mxcli.org).

## Demo video

[![ServiceDesk Copilot — a narrated tour (4 min)](https://img.youtube.com/vi/YLLsEZe-5h0/maxresdefault.jpg)](https://youtu.be/YLLsEZe-5h0)

A narrated four-minute tour of the app: the chat with its cards and actions, returns,
delivery notices, the hand-over to a person, the wiki and the MCP server.

## What it is for

A demo app for testing the Mendix 11.16 Agents Kit 2 features. Service-desk staff chat
with an AI support agent that looks up orders and tickets, answers from a policy and FAQ
knowledge base, and creates tickets or refunds after the user approves. A triage agent
classifies incoming tickets and uploaded documents. The app also publishes its tools over
MCP and uses tools from an external MCP server.

## What it keeps track of

- **Customer**, who has many **Orders**
- **Ticket**, linked to a Customer and optionally an Order. A Ticket has many **Attachments**.
- **RefundRequest**, one per Order
- The product catalog: **Product** (with parts, compatibility and **Supplier**), **KnownIssue** and
  recall, and the **OrderLines** of an order. SPARQL reads it, and the rest of the app, through
  DuckDB inside the runtime (see Product knowledge graph).
- Steps people act on: ticket triage, then assignment, then resolution, with refund
  approval. This is modelled as a **workflow** that includes an AI Agent Task.
- Counts across records: open tickets per category and priority, and refund totals.
  These are **view entities** feeding an admin dashboard.
- Agents, chat history, traces and token usage come from the Agents Kit modules
  (GenAI Commons, Agent Commons, Conversational UI, Agent Editor and others).

## Who logs in

| Role | May do |
|---|---|
| Customer | Chat with the agent; see only their own orders and tickets |
| SupportAgent | See all tickets; approve agent actions; handle workflow tasks |
| Administrator | Configure agents, models, keys, MCP and knowledge bases; view traces and token usage |

## Build details

- Mendix **11.16.1**, theme **signal**
- Every MDL script in `mdlsource/` starts with `mdl 1;`
- Scope, split into slices: `docs/brain/plan/` (run `./mxcli brain plan` for progress)
- Research findings and tooling notes: `FINDINGS.md`

## Run it

Generate a local encryption key once. The file is git-ignored, and a fresh container needs a new one:

```bash
python3 -c "import secrets,string; print(''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range(32)), end='')" > .mxcli/encryption.key
```

Then start the app. Keys are read from environment variables and never written to a file:

| Constant | Environment variable | Needed for |
|---|---|---|
| `ServiceDesk.MxGenAIKey` | `GENAI_TEXT_KEY` | Mendix Cloud GenAI text model (design-time agents) |
| `ServiceDesk.MxGenAIKnowledgeBaseKey` | `MX_KB_KEY` | Mendix Cloud GenAI knowledge base (SupportAgent) |
| `ServiceDesk.MxGenAIEmbeddingsKey` | `MX_EMBEDDINGS_KEY` | embeddings for the PgVector knowledge base (runtime agent) |
| `ServiceDesk.OpenRouterApiKey` | `OPENROUTER_KEY` | the runtime agent on OpenRouter |

Each one is optional: without it, that part is skipped and the app still starts. The two local-only secrets go in git-ignored files, so `mxcli run restart` works:

```bash
(umask 077; printf mendix > .mxcli/pgvector.password; printf local-dev-introspection-secret > .mxcli/oauth-client.secret)
```

To share a preview, run with `--hub https://hub.mxcli.org` instead of `--local` (with `MXCLI_HUB_KEY` set), and leave out `ApplicationRootUrl`, because the hub sets it. While the hub is on, test locally at `http://127.0.0.1:8080`, not `localhost`. Chat streaming fails on `localhost` then; see `FINDINGS.md`.

```bash
./mxcli run --local --watch --detach --ensure-db -p ServiceDeskCopilot.mpr --runtime-setting ApplicationRootUrl=http://localhost:8080/ --runtime-setting Kafka.BootstrapServers=127.0.0.1:9092 --constant Encryption.EncryptionKey=@file:.mxcli/encryption.key --constant ServiceDesk.MxGenAIKey=@env:GENAI_TEXT_KEY --constant ServiceDesk.MxGenAIKnowledgeBaseKey=@env:MX_KB_KEY --constant ServiceDesk.MxGenAIEmbeddingsKey=@env:MX_EMBEDDINGS_KEY --constant ServiceDesk.PgVectorPassword=@file:.mxcli/pgvector.password --constant ServiceDesk.VectorDbReaderPassword=@file:.mxcli/vectordb-reader.password --constant ServiceDesk.OAuthClientSecret=@file:.mxcli/oauth-client.secret --constant ServiceDesk.OpenRouterApiKey=@env:OPENROUTER_KEY --constant OIDC.ClientSecret=@file:.mxcli/lake-oidc.secret --constant OIDC.EncryptionKey=@file:.mxcli/oidc-encryption.key
```

The MCP server needs `ApplicationRootUrl`, which `run --local` otherwise leaves unset. Without it the app still starts, without the MCP server.

`Kafka.BootstrapServers` sends entity changes to the data lake (see "Entity changes in the data lake"). Without it the app runs as before and publishes no changes.

Run the scripts in `mdlsource/` in file order. They need an mxcli built from `main` after 2026-11-10 13:45 UTC, or a nightly from 2026-11-11 on: `07-agents.mdl` writes each agent's selected model and the MCP services' endpoints, which older builds reject.

Live model tests cost GenAI units, so they are kept apart from `tests/`. Start the app as above with `--test-endpoint`, then run:

```bash
./mxcli test tests-live/ -p ServiceDeskCopilot.mpr --attach
```

Demo users:

| User | Password | Role |
|---|---|---|
| demo_customer | DemoCustomer1! | Customer, linked to Ada Jansen |
| demo_agent | DemoAgent1234! | SupportAgent |
| demo_administrator | DemoAdmin1234! | Administrator |
| demo_catalog | DemoCatalog123! | Catalog manager (support agent who maintains the product catalog) |

## Studio Pro on your laptop

The project has a **Local PostgreSQL** configuration for running from Studio Pro 11.16.1 against a PostgreSQL on your own machine (`mdlsource/98-local-configuration.mdl`). The Default configuration uses Mendix's in-memory database, which this app cannot run on: the wiki's full-text search and the product graph's SPARQL engine need PostgreSQL.

1. **The database.** The configuration expects PostgreSQL at `localhost:5432`, database `servicedeskcopilot`, user `mendix`, password `mendix`. Either create that user and database:

   ```bash
   psql -U postgres -c "create role mendix login createdb password 'mendix'" -c "create database servicedeskcopilot owner mendix"
   ```

   or point the configuration at your own: **App > Settings > Configurations > Local PostgreSQL > Database**.
2. **Make it active.** In the same dialog, choose **Local PostgreSQL** as the active configuration, then Run locally. On first start the runtime creates the tables, and the app seeds the demo data, the product catalog and the bikes' BOM. Sign in with the demo users below.
3. **The keys, on the configuration's Constants tab.**
   - Without them the app starts, but the assistant cannot answer.
   - `ServiceDesk.MxGenAIKey` (and `MxGenAIKnowledgeBaseKey`, `MxGenAIEmbeddingsKey` for the knowledge base): your Mendix Cloud GenAI keys.
   - `Encryption.EncryptionKey`: any 32 characters. The runtime agent stores its keys encrypted with it.
   - `ServiceDesk.OpenRouterApiKey`: optional, for "Assistant (OpenRouter)".
   - Studio Pro keeps these values in the project, so do not commit the project with your keys in it.
4. **The product graph** runs inside the runtime. On first use DuckDB downloads its `rdf` and `postgres` extensions for your platform (Windows, macOS or Linux), so the first query needs internet access.
5. **Optional extras.** These are not needed to run the app; each feature degrades with a log line:
   - parcel tracking and delivery notices: start the fake carrier with `python3 tools/carrier-mcp/server.py`;
   - the PgVector knowledge base: create a `servicedesk_vectors` database with the `vector` extension, and set `ServiceDesk.PgVectorPassword`;
   - OAuth on the MCP server: Keycloak, see the MCP section.
   - the agent bus: start duckgraphlake (see the Agent bus section). Business Events refuses to start without `BusinessEvents.ServerUrl`, which the configuration sets to `127.0.0.1:9092`; with nothing listening there the app starts and logs heartbeat errors.

## What to try

| As | Where | What happens |
|---|---|---|
| demo_customer | Assistant | Ask about an order (SO-10001 to SO-10003), ask where a late parcel is (uses the carrier MCP server), or ask for a refund. The refund waits for your Confirm. |
| demo_customer | Assistant | Your chats are listed on the left: pick an earlier chat, start a **New chat**, or delete one. Opening the assistant again, or the floating chat on Tickets, continues your latest chat. |
| demo_customer | Tickets → New ticket | The ticket-handling workflow starts, and AI triage fills in category, priority and summary. |
| demo_customer | Ticket → Add attachment | Upload a PDF or image. The document agent writes a summary of it. |
| demo_agent | My tasks | Claim *Resolve the ticket*, choose Resolved or Refund needed, then approve or reject the refund. |
| demo_agent | Assistant | "How urgent is ticket 1005?" The support agent calls the triage agent as a tool. |
| demo_customer | Assistant | "Is the e-bike from my order SO-10003 affected by any recall, and which suspension seat post fits it?" The answer comes from the product knowledge graph (SPARQL, through an MCP server). The battery recall covers batch B2603 only, and this bike is batch B2605. |
| demo_agent | Assistant | "Are both policy documents in the knowledge base?" The GetKnowledgeBaseStatus tool reads the PgVector database over SQL. Customers are refused. |
| demo_agent | Policy documents → Chunks (SQL) | The chunks stored for a document, read from the PgVector database through the External Database Connector. |
| demo_agent | Assistant (OpenRouter) | The same questions, answered by the runtime agent on a free OpenRouter model. |
| demo_agent | Policy documents | Upload `docs/demo-policies/*.md` and click *Load into knowledge base*. After about two minutes, ask either assistant "Can a customer return an e-bike after 10 days and 30 km?" |
| demo_agent / demo_administrator | Dashboard | Open tickets per category and priority, and refund totals. |
| demo_administrator | Token usage, Traces, Agents | GenAI usage, traces and the imported agents. |

## MCP servers

The support agent also **uses** an external MCP server: a stand-in parcel carrier in `tools/carrier-mcp/` (Python MCP SDK 2.x). Start it next to the app so the agent can track parcels:

```bash
python3 tools/carrier-mcp/server.py
```

The app itself **publishes** an MCP server too:

The app publishes `get_order_status`, `search_tickets` and a `ticket_reply` prompt at `http://localhost:8080/servicedesk/mcp` (streamable HTTP, protocol 2025-03-26). Clients sign in with an app account, sent as `Username` and `Password` headers. Tools run as that user, so a customer only reaches their own orders and tickets. An MCP client config for Claude Code:

```json
{ "mcpServers": { "servicedesk": { "type": "http", "url": "http://localhost:8080/servicedesk/mcp",
  "headers": { "Username": "demo_customer", "Password": "DemoCustomer1!" } } } }
```

### OAuth 2.0 (Keycloak)

A second copy of the server, `http://localhost:8080/servicedesk-oauth/mcp`, takes OAuth 2.0 bearer tokens instead of app passwords. The issuer is a local Keycloak with the same demo users:

```bash
sh tools/keycloak/start.sh
```

MCP clients find the issuer themselves: the 401 response points to the protected-resource metadata, which names `http://localhost:8280/realms/servicedesk`. Sign in with client `mcp-client` (authorization code + PKCE, scope `mcp:tools`). Tokens without that scope, or issued to another client, get 401. `python3 tests-live/mcp/oauth_test.py` runs the whole flow headlessly. The Keycloak admin console is at http://localhost:8280/admin (admin/admin). Everything here is a local development setup: plain HTTP, and a known client secret.

## Agent bus: agents asking agents (A2A over Kafka)

Agents ask each other over Kafka, with Mendix Business Events, in the shape of the A2A protocol (`mdlsource/28-agent-bus.mdl`).

- **The message.** An `AgentMessage` is a task or a result: task id, context id, sender, recipient, A2A status (submitted, working, completed, failed) and text. Text over 200 characters travels as parts (Part n of Parts), like A2A's message parts, and the receiver joins them.
- **In the app.** The SupportAgent has two tools:
  - `list_agents`: the agent cards.
  - `ask_agent`: sends a task and waits for the result, up to `ServiceDesk.AgentBusTimeoutSeconds`.

  The **CatalogAgent** answers tasks about compatibility, mount points, sizes and recalls, with the catalog tools. Ask Ada's assistant "please ask the catalog specialist whether the SSP-31 fits my EB-200" and it delegates.
- **Outside the app.** Any agent that can use MCP can ask the app's agents through the broker:

  ```bash
  python3 tools/agent-bus/ask.py CatalogAgent "Does the SSP-31 seat post fit the EB-200?"
  ```

  It uses the broker's MCP tools `produce` and `read_topic` (at `http://127.0.0.1:9495/mcp`): post a task with the CloudEvents headers, then read the topic for the result.
- **For staff.** The **Agent bus** page lists every task: who asked whom, the status, and the full question and answer, plus the agent cards.
- **The broker** is duckgraphlake, a single binary. It speaks Kafka, and keeps every message as a table readable over SQL, SPARQL, OData and MCP (tested with builds d818eeb and 3f2fcc7). It also takes the app's entity changes; see "Entity changes in the data lake". It is not in the repository: put its release archive (`duckgraphlake-<build>-<os>_<arch>.tar.gz`) in the project root, unpack it to `/opt/duckgraphlake`, or set `DUCKGRAPHLAKE`, and `tools/start-helpers.sh` starts it on `.agentbus/` (git-ignored). Its web UI is at `http://127.0.0.1:9495/`.
- **Configuration.** Both configurations set `BusinessEvents.ServerUrl` 127.0.0.1:9092, a blank `EventBrokerSpace` and `ChannelName` agent-bus. With the space blank, `ChannelName` is the single topic for every message, which lets the app read its own messages.
  - Business Events will not start the app without a `ServerUrl`.
  - With the broker down, the app starts and logs heartbeat errors, and `ask_agent` answers at once that the bus is not reachable.
- **Tests** start a runtime of their own, which would join the bus's consumer group and stall it for a minute or two. Give it its own topic and group:

  ```bash
  ./mxcli test tests/ -p ServiceDeskCopilot.mpr --local --constant BusinessEvents.ChannelName=agent-bus-test --constant BusinessEvents.CustomConsumerGroupIdPrefix=mxtest
  ```

## Entity changes in the data lake

The app streams every change to its customers, orders, tickets, refund requests and products to the data lake, duckgraphlake, which is also the agent bus's broker. The change data capture service `ServiceDesk.ServiceDeskCDC` (`mdlsource/29-entity-cdc.mdl`) publishes one topic per entity, `cdc.ServiceDeskCopilot.<Entity>.1.local`. On first start it sends a snapshot of every row, and after that each commit.

The lake turns each topic into an Iceberg table and two views, `servicedeskcopilot.<entity>` (current state) and `servicedeskcopilot.<entity>_history` (every change). It also generates a graph of them for SPARQL and OData. An association arrives as a list of ids, so a join uses `list_contains`:

```sql
select c.Name, count(*) as orders, sum(o.TotalAmount) as total
from servicedeskcopilot.order o
join servicedeskcopilot.customer c on list_contains(o.Order_Customer, c.id)
group by 1
```

Run it in the lake's web UI (`http://127.0.0.1:9495/`), over its MCP `sql` tool, or with psql on port 5433. Two things to know:

- **The broker setting.** The runtime finds the broker through the custom runtime setting `Kafka.BootstrapServers`, which the run command above passes. MDL cannot store it in a configuration yet (ako/mxcli#2947); in Studio Pro, add it under the configuration's *Custom* tab.
- **Tests.** `mxcli test` does not pass the setting, so a test runtime publishes nothing and test data stays out of the lake.

## Lake dashboard

`tools/start-helpers.sh` loads every dashboard in `tools/lake/dashboards/` into the lake when it starts. To see them, open the lake's web UI at `http://127.0.0.1:9495/` and go to Dashboards. **Service Desk Copilot** refreshes every 30 seconds:

- **Agent bus figures:** how many tasks there are, the share answered, the median answer time, and the answer time per agent.
- **Who asked whom:** a board with one swimlane per asking agent, and the question, the agent that took it and the answer as cards joined by lines. Hovering a card highlights its trace. A task with no result yet shows as *waiting*.
- **The app's data,** from the change history: open tickets, tickets per status, revenue per customer, rows received per entity, and the latest changes.

The bus panels read the topic's own table, `"local__agent-bus"`. The lake also makes one view per producer (`servicedeskcopilot.agentmessage`, `bikefitagent.agentmessage`, ...), but each holds only the messages from its own source. To change a panel, edit the JSON file and run start-helpers again, or edit the dashboard in the web UI and copy it back to the file with `GET /api/dashboards/servicedesk`.

## Single sign-on through the data lake

The data lake (duckgraphlake) is also a development identity provider and HTTPS ingress. `tools/start-helpers.sh` writes its configuration to `.agentbus/server.toml`, which sets up two things:

- **The ingress.** The app is served at `https://frontend.servicedesk.local:8443/`, with its own host name so its session cookie is not shared with other apps on `localhost`.
- **The issuer.** An OpenID Connect issuer at `http://127.0.0.1:9495`, with the app as client `frontend` (its name in the lake's `[landscape]`) and one user, `sam.agent`.

The script also makes three secrets once, in git-ignored files, and gives the lake only their SHA-256:

- `.mxcli/lake-oidc.secret`: the client secret;
- `.mxcli/oidc-encryption.key`: the OIDC module's encryption key;
- `.mxcli/lake-sso.password`: the password for `sam.agent`.

To try it:

1. Add the host names once, on the machine your browser runs on (for a devcontainer that is the laptop, not the container):

   ```
   127.0.0.1       servicedesk.local
   127.0.0.1       datalake.servicedesk.local
   127.0.0.1       frontend.servicedesk.local
   ```

2. Start the helpers (`tools/start-helpers.sh`) and then the app with the run command above. It passes the two OIDC secrets.
3. Trust the lake's development CA once. The lake makes it on its first start, in the project folder, so on a Mac you can run this from the project folder in a host terminal:

   ```bash
   security add-trusted-cert -r trustRoot -k ~/Library/Keychains/login.keychain-db .agentbus/.duckgraphlake/tls/ca.pem
   ```

   Restart the browser afterwards. Deleting `.agentbus/` makes a new CA, which has to be trusted again. Then open `https://frontend.servicedesk.local:8443/`.
4. On the login page, click **Sign in with the data lake** and sign in as `sam.agent`.

The first sign-in creates a SupportAgent account named after the user, with the name and email from the lake's claims. `http://localhost:8080` keeps working, with both the password form and the button.

How it is wired:

- **Ports.** The browser needs 8443 (the ingress) and 9495 (the sign-in page). The devcontainer forwards both, on the same port numbers.
- **Module.** The app uses the OIDC SSO module (Marketplace 5.0.1, with UserCommons 3.0.0).
- **Client.** `mdlsource/30-sso.mdl` sets the client constants in both configurations, and `ASU_App` creates the client at startup from the issuer's discovery document.
- **Callback URL.** With multi-domain support on, the callback is built from the ingress's forwarded headers, so the app needs no `ApplicationRootUrl` change.
- **Admin.** UserCommons would disable MxAdmin at startup; the script turns that off.

The MCP server's OAuth still uses Keycloak. The lake's issuer has no token introspection endpoint (RFC 7662), which the app's token check calls.

## Runtime agent on OpenRouter (free models)

"Assistant (OpenRouter)", for support agents and administrators, chats with **Support Agent (runtime)**. It is built at runtime in Agent Commons and runs on a free OpenRouter model (`ServiceDesk.OpenRouterModel`) through the OpenAI Connector. It is created at startup from Agent Commons export JSON. Administrators can then change it, add versions and run tests on the **Agents** page without a redeploy.

Pass the API key per run: `--constant ServiceDesk.OpenRouterApiKey=@env:OPENROUTER_KEY`.

Free models are often rate-limited. If the assistant answers with an error, try again, or set `ServiceDesk.OpenRouterModel` to another free model that supports tool calls.

## Policy knowledge bases

*Load into knowledge base* on the **Policy documents** page splits a document into paragraphs and loads them twice:

- into a **Mendix Cloud GenAI** knowledge base (collection `policies`), used by the design-time SupportAgent. It needs `MX_KB_KEY`.
- into a **PgVector** knowledge base in a local PostgreSQL database, used by the runtime agent. It is embedded by a Mendix Cloud GenAI embeddings model, because OpenRouter has no embedding models. It needs `MX_EMBEDDINGS_KEY` and a database with pgvector.

**pgvector itself.** The devcontainer has it: its Dockerfile builds pgvector 0.8.7 against the container's PostgreSQL 15. Debian 12 has no pgvector package, and the one from apt.postgresql.org only installs together with that repository's own server build. Elsewhere, install pgvector for your PostgreSQL version (see [pgvector's installation notes](https://github.com/pgvector/pgvector#installation)).

**The database**, once per container, as the `postgres` superuser: the `mendix` role may not create the extension.

```bash
sudo su postgres -c "psql -d postgres -c 'create database servicedesk_vectors owner mendix' && psql -d servicedesk_vectors -c 'create extension vector'"
```

Change the database with the `ServiceDesk.PgVectorJdbcUrl`, `ServiceDesk.PgVectorUser` and `ServiceDesk.PgVectorPassword` constants.

## Product knowledge graph (SPARQL inside the runtime)

The support agent's product answers are grounded in a **product knowledge graph**: products, parts and compatibility, suppliers, known issues and recalls, what each order contains (with battery production batches), and the wiki. It needs **no graph database and no extra server**: only the Mendix runtime and its PostgreSQL database.

- **The data is app data.** It lives in the app's own entities (`Product`, `Supplier`, `KnownIssue`, `OrderLine`, see `mdlsource/24-product-catalog.mdl`).
- **The runtime answers SPARQL over it** (`mdlsource/25-sparql-in-runtime.mdl`). The module depends on `org.duckdb:duckdb_jdbc`, so an in-process **DuckDB** runs inside the Mendix runtime. `javasource/servicedesk/graph/SparqlGraph.java` attaches the app database **read-only**, with the runtime's own database settings. It creates the views in `resources/sparql/views.sql`, and DuckDB's [`rdf` extension](https://duckdb.org/community_extensions/extensions/rdf) translates each query into SQL through an **R2RML mapping** (`resources/sparql/mappings`). Every query reads the current data; nothing is copied.

| Dataset | Mappings | Who queries it |
|---|---|---|
| `catalog` | products, suppliers, issues, the wiki (pages, `linksTo`, `mentions` a SKU) | the **AI's product tools**. It holds no orders, so no prompt or `sparql_query` can reveal a customer's order. |
| `products` | the catalog plus orders and their lines | only the app, after checking who is asking: GetOrderProducts (`mdlsource/20-order-products-tool.mdl`), the Product graph outline, and the reference API behind the chat cards and the explorer |
| `app` | all of that plus every order's status and customer, customers (no e-mail) and tickets | server-side microflows (`JA_Sparql_Query` with `Dataset = 'app'`) |

The product tools are `find_product`, `compatible_parts`, `known_issues`, `product_outline` and a read-only `sparql_query` (SELECT and ASK only, at most 50 rows). They are in-app microflow tools of the support agent (`Tool_Product_*`, logic in `ProductTools.java`), and the same tools are published on the app's own MCP server. What an order contains comes from the app's **GetOrderProducts** tool. Like GetOrderStatus, it only finds the signed-in customer's own orders.

`python3 tests-live/mcp/product_graph_test.py` checks every tool through the app's MCP server, including that the catalog holds no orders, even for a query over every triple.

**Extensions.** DuckDB needs two extensions, `rdf` and `postgres`. By default the runtime downloads them on first use into its temp folder. For a server without internet access, bundle them into `resources/sparql/extensions` before packaging the app. This uses `pip install duckdb`, on the platform the app will run on:

```bash
sh tools/product-catalog/bundle-extensions.sh
```

A query across the whole app, from a microflow (`JA_Sparql_Query`, dataset `app`): which customers bought something a recall affects, directly or as a component of a bike, and which battery batch they got:

```sparql
PREFIX shop: <https://example.org/bikeshop#> PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
SELECT ?customer ?order ?sku ?batch ?recall WHERE {
  ?i a shop:Recall ; shop:issueId ?recall .
  { ?i shop:affects ?p } UNION { ?p shop:hasComponent ?part . ?i shop:affects ?part }
  ?p shop:sku ?sku . ?o shop:hasLine ?l ; shop:orderNumber ?order ; shop:placedBy ?c .
  ?l shop:product ?p . OPTIONAL { ?l shop:batch ?batch } ?c rdfs:label ?customer }
```

The catalog is seeded once from `tools/product-catalog/products.ttl`, the Turtle file Fuseki used to serve. `generate_catalog_seed.py` turns it into `mdlsource/24b-product-catalog-seed.mdl`. The app has no catalog edit pages yet.

### Product graph page (SPARQL from the app)

Support agents and administrators also get a **Product graph** page: an outline of the whole graph, built with the Tree node widget. Open a class (Part, Order, Supplier, Wiki page...) to see its members, and a member to see its facts. → is a link to another node, and ← is a node that links here, such as the orders containing a part or the recall affecting it.

The app reads the graph itself (`mdlsource/14-product-graph-outline.mdl`). It runs one SPARQL SELECT (`tools/product-catalog/queries/outline.rq`) on the `products` dataset with `JA_Sparql_Query`. A JSLT data transformer flattens the SPARQL JSON results, and an import mapping stores the rows as `GraphNode` objects; each row carries its parent's key. The outline loads the first time the page opens. **Reload from graph** replaces it, and keeps the last snapshot (with a message) when the query fails.

## Catalog workspace (maintaining the master data)

Catalog managers maintain the master data the chat, the graph and the 3D viewer are built on (`mdlsource/27-catalog-workspace.mdl`). Sign in as `demo_catalog` / `DemoCatalog123!` (role **Catalog manager**: a support agent who also edits the catalog). Administrators can edit too; support agents and customers cannot open these pages.

- **Catalog** (`/p/catalog`): the products on the left (filter by SKU, name or kind), and the selected product's tabs on the right:
  - **Details:** name, kind, supplier, price, warranty; wheel size, seat post diameter, brakes and rack mount for bikes.
  - **Compatibility:** what it fits on, and what fits it, with Add and Remove.
  - **Bill of materials** (bikes): fitted and standard parts, with quantity.
  - **Mount points** (bikes): code, name, fit size and position.
  - **3D model:** for a bike, a live preview that is redrawn after every saved change, using the **ModelPreview** widget (`widgets-src/ModelPreview`). For a part, **Edit the 3D model** opens where it mounts, its fit size, its explode direction and its shapes, previewed on a bike that carries it. A part a bike cannot take is listed under the preview with the reason.
- **Catalog quality** (`/p/catalog-quality`): checks the catalog the way the chat and the viewer see it, mostly SPARQL over the graph (`CatalogQuality.java`). Each finding links to the product.
  - Errors: a part on or for a bike with no 3D model; compatibility that contradicts the fit sizes ("needs 30.9 mm and the bike's seat tube is 27.2 mm"); compatibility with a part whose mount point the bike lacks.
  - Warnings: a product without supplier or price, a recall that names no batch, a wiki page naming an SKU the catalog does not have.

**Ground rules**
- Every catalog record keeps when it was last changed and by whom (`ChangedDate`, `ChangedBy`).
- The role reads and writes; the pages' flows do the creating and deleting.
- A save discards the product graph snapshot, and the next explorer or API call rebuilds it. A SPARQL query reads through its own database connection, so it only sees committed data: rebuilding inside the save itself would always be one change behind.

## SQL to the vector database

The app also reads the PgVector database (`servicedesk_vectors`) with plain SQL, through Mendix's **External Database Connector** (`mdlsource/06b-vector-db-sql.mdl`), as a read-only user. Create the user once, with its password in a git-ignored file:

```bash
(umask 077; python3 -c "import secrets,string; print(''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range(24)), end='')" > .mxcli/vectordb-reader.password)
```

```bash
{ printf "create role servicedesk_reader login password '%s';\n" "$(cat .mxcli/vectordb-reader.password)"
  echo "grant connect on database servicedesk_vectors to servicedesk_reader; grant usage on schema public to servicedesk_reader; grant select on all tables in schema public to servicedesk_reader; alter default privileges for role mendix in schema public grant select on tables to servicedesk_reader;"
} | sudo su postgres -c "psql -v ON_ERROR_STOP=1 -d servicedesk_vectors"
```

The password goes to psql on standard input, so it does not show up in the process list. Then add `--constant ServiceDesk.VectorDbReaderPassword=@file:.mxcli/vectordb-reader.password` to the run command, as the one above does.

## Rich chat answers (cards)

Agent answers show **cards** instead of a wall of text: an order or parcel with its tracking timeline, a product, a recall, a ticket, a refund. The agents are told (in their system prompts) to put the key facts from their tool results in a ` ```card ` block of JSON. The chat renders the block as a card and renders the rest as markdown.

The cards come from the app's own pluggable widget, **ChatRichText** (`widgets-src/ChatRichText`, React + markdown-it, raw HTML escaped). `mdlsource/13-chat-rich-text.mdl` puts it in place of both Markdown viewers in Conversational UI's message snippet. **That customises a Marketplace module:** run the script again after updating Conversational UI. The runtime agent gets the card rules at startup, unless its prompt already has them, so an administrator's other prompt edits are kept.

Build the widget after changing it, then reinstall it:

```bash
cd widgets-src/ChatRichText && npm install && npm test && npm run build
```

```bash
cp widgets-src/ChatRichText/dist/1.0.0/com.servicedesk.widgets.ChatRichText.mpk widgets/ && ./mxcli widget init -p ServiceDeskCopilot.mpr
```

### A2UI surfaces in the chat

Answers can also hold **A2UI** (Agent-to-User Interface): a ` ```a2ui ` block of A2UI 1.0 messages, one per line or as a JSON array. The 0.9.1 spellings are read too.

- **The renderer** (`components/A2uiView.tsx`, with the data side in `a2ui.ts`) draws the basic catalog in the chat's style:
  - Text, Image, Icon, Row, Column, List, Card, Tabs, Modal, Divider;
  - Button, TextField, CheckBox, ChoicePicker, Slider, DateTimeInput.

  It also draws this app's own catalog, whose one component, **ServiceDeskCard**, is any of the chat's cards: `{"id":"root","component":"ServiceDeskCard","card":{"type":"order",…}}`.
- **Data binding.** Inputs write to the surface's data model in the browser, and bindings use `{"@path": …}`, relative inside templates.
- **Buttons.** A button's event is sent as the user's next message: its `userMessage`, or its name, followed by the context values it names. That is how the agent that drew the form hears about it.
- **Safety.** It is data, never markup: unknown components are left out, every value is shown as text, and media only come from the app itself or `data:` URLs.
- **Who sends it.** UI comes from agents outside the app: the **BikeFitAgent** (`tools/agent-bus/fit_agent.py`, started by `tools/start-helpers.sh` with the broker) answers over the agent bus with a form, then with the size as a ServiceDeskCard. The SupportAgent copies such blocks into its answer unchanged, and never writes A2UI itself. Try "Which frame size do I need?". On start, the agent answers any question sent to it in the last five minutes that is still unanswered (`--catch-up`), so a question asked while it starts is not lost.

## Delivery statistics, charts and product outlines in the chat

Ask the assistant "On average, how long did my orders take to deliver?" or "Where is most time spent delivering my parcels?" and the answer is a **chart card**. Ask for "an overview of the EB-200" and it is a **product outline card**: a collapsible tree of what the product ships with, what fits it, what it fits on, and its known issues and recalls.

- **Delivery data** comes from the carrier. `tools/carrier-mcp/server.py` serves each parcel's scans over MCP (`track_parcel`, for the agent) and over plain REST (`GET /api/parcels`, for systems). The app syncs them at startup (`mdlsource/16-delivery-statistics.mdl`) into `Shipment` and `TrackingEvent`, and labels each scan with the leg it ends: warehouse, to the hub, at the hub, last mile. View entities (OQL) aggregate the legs per carrier, hub and customer. The agent tool **GetDeliveryStatistics** reads them, scoped to the customer's own orders, so the model reports numbers the database computed.
- **Demo history**: `python3 tools/demo-data/generate_deliveries.py` writes the carrier's `parcels.json` and the matching seed of 48 historical delivered orders (`mdlsource/15-order-history-seed.mdl`, generated; SO-10101 and up). DHL's Venlo hub is slow on purpose.
- **Clickable references**: any card field, item, chart label or outline node with a `ref` (a SKU, supplier, issue id or order number) is a link. Clicking it loads that node's details from the product graph, through `GET rest/productgraph/v1/nodes/{ref}` (`mdlsource/17-graph-node-api.mdl`). The endpoint uses the signed-in user's session, and a customer never sees another customer's orders in it.
- The outline card comes ready-made from the product graph MCP server's `product_outline` tool.

## Return requests: a workflow with agent steps

A customer asks the assistant to return something ("I'd like to return the child seat from order SO-10001, it doesn't fit"). The assistant looks the item up and starts the return once the customer confirms. Then the **WF_ReturnRequest** workflow (`mdlsource/18-return-requests.mdl`) runs:

1. **AI: check eligibility.** The ReturnEligibilityAgent reads the returns policy and the order's delivery facts (delivered on, days since delivery), and decides **Eligible**, **Not eligible** or **Needs review**. Its decision picks the workflow's path. When it cannot answer, the return goes to a person.
2. **Review the return** (support agent, only for Needs review): accept or decline, and write the reason the reply is based on.
3. **AI: draft the reply.** The ReturnReplyAgent writes the message, with a return label code for an accepted return.
4. **Approve the reply** (support agent): edit and send it, or **Ask AI to rewrite** with instructions, which loops back to step 3.
5. For an accepted return: **Confirm the parcel is back**, with a weekly reminder to the customer (at most 3). Then the refund is requested for a support agent to approve, and the return closes.

Customers follow their returns on the **Returns** page and can ask the assistant about them (tool GetReturnStatus). Support agents find the tasks under **My tasks**.

Start the helper server (the fake carrier) with `sh tools/start-helpers.sh`; a recycled container stops it. The product graph needs none.

## Product explorer and graph cards

The product graph can be explored as a network, not only as an outline:

- **Product explorer** (menu, all roles; `mdlsource/19-product-explorer.mdl`, widget `widgets-src/GraphExplorer`). Search for a product, part, supplier, issue or order, and click a node to show its neighbours (dashed nodes are not expanded yet). Switch relation types on and off with the buttons above the graph. The panel shows the selected node's values and links. Colours mark the kind: bike, part, accessory, supplier, known issue, recall, order. Open it on a node with `p/product-explorer?ref=BAT-418`.
- **Graph cards in the chat**: ask "how is the BAT-418 battery connected to other products?" and the answer carries a small network around it, expandable in place, with a link to open it in the explorer.

Both draw with Cytoscape.js from one shared component (`widgets-src/shared/graph`, copied into each widget by its prebuild step). They read the graph through the reference API: `GET rest/productgraph/v1/nodes/{ref}` for a node and its links, and `GET rest/productgraph/v1/nodes?q=` to search. The API uses the signed-in user's session, so a customer finds and sees no orders but their own.

Build the widgets after changing them (`npm install` once in each):

```bash
cd widgets-src/ChatRichText && npm run build && cd ../GraphExplorer && npm run build
```

```bash
cp widgets-src/*/dist/1.0.0/*.mpk widgets/ && ./mxcli widget init -p ServiceDeskCopilot.mpr
```

Restart the app after installing a new widget package: the watch loop does not pick up `.mpk` changes.

## The chat page: three columns, dark glass

The assistant page (`ServiceDesk.Chat_WithHistory`, `mdlsource/12-chat-history.mdl`) has three columns: your chats, the conversation, and a details panel. On a narrow window they stack. It is designed on a Claude Design canvas ("ServiceDesk Copilot — dark glass chat"), and the whole app uses the matching **glass** theme: translucent, blurred panels over a deep navy ground with a teal and a violet glow.

- **Theme:** `theme/mxcli-themes/glass/`, created with `mxcli theme create glass --from design/glass-tokens.css --base console` and applied with `--variant dark`. Its skin (the glows, the glass panel recipe, top bar and sidebar, buttons and inputs) is the `mxcli-glass-skin` mixin in `_mxcli-glass.scss`. The chat page's own layout is in `themesource/servicedesk/web/main.scss` (`.sd-*`).
- **Fonts:** the theme names Inter and JetBrains Mono but ships no font files, so they show only where installed; otherwise the system UI font is used.
- **Other pages:** data grids sit in one glass panel each, Plotly charts (Token usage, Traces) draw on a transparent background, and the icon menu scrolls on its own when it is longer than the window.
- **Home** (`ServiceDesk.Home`, in `mdlsource/99-app-shell.mdl` because it links to pages from every script) is a glass hero with "Ask the assistant", then a tile per area. Mendix hides a tile whose page the user may not open, so a customer sees Tickets, Orders, Returns and Product explorer, and staff also see My tasks and Dashboard.

### Details panel

`ServiceDesk.DS_ChatDetails` (`mdlsource/11c-chat-details.mdl`) fills the panel. It refreshes by itself a few seconds after an answer, and its refresh button reloads it on demand.

- **Customers** see **Context**: the orders the assistant looked up in this chat, as cards with status, carrier, tracking code and every tracking scan. The order numbers come from the tool calls' input and are found again through `SUB_FindOrderForCurrentUser`, so a customer never sees another customer's order there.
- **Support agents and administrators** get three tabs:
  - **Metrics:** tokens, estimated cost, model and tool calls, answer time, a bar per question, and each question's steps (below).
  - **Tool calls:** every tool call in the chat, per question, with its input and raw result. This used to sit inside the conversation.
  - **Context:** the same as for customers.

## Conversation metrics for staff

The Metrics tab of the details panel shows what the Agents Kit recorded for the open chat (`mdlsource/11b-chat-metrics.mdl`). It works the same for both assistants.

- **Summary card:** estimated cost, tokens in and out, model calls, tool calls and answer time; tokens and cost per model; a bar per question.
- **Per question:** a collapsed section with each model call (time, tokens in → out) and, under it, the tools that call ran. An agent that ran as a tool, such as the triage agent, is listed under its tool call and counted in the totals. Its trace is found by its start time falling inside the tool call.

The data comes from the GenAICommons traces, which are stored because `GenAICommons.StoreTraces` is on. The panel reads them in a microflow, so staff need no trace-monitoring role. Customers do not get the tab: the panel only computes metrics for staff.

Costs are estimated from **Model prices** (administrators' menu). The first price whose text appears in the model's name applies, for example `Sonnet 5.5` or `:free`. The free OpenRouter models are seeded at 0. Mendix Cloud models have no price until an administrator enters one, and until then the panel says "no price set" and leaves them out of the estimate.

## Map cards

The chat draws maps with Leaflet (`widgets-src/ChatRichText/src/components/MapView.tsx`). Two uses:

- **A parcel's route:** an order or parcel card with a `route` (the scans' places, oldest first) shows numbered stops joined by a line. The current stop pulses, and a delayed stop is amber. The details panel's order cards get the route from the tracking scans.
- **Points sized by a value:** a `map` card with `points`, for example the days parcels wait at each carrier hub from GetDeliveryStatistics, shows circles sized by the value, with the largest emphasised.

```card
{"type":"map","title":"Days waiting at each hub","unit":"days","points":[{"place":"Venlo","value":2.9,"label":"DHL"},{"place":"Utrecht","value":0.9,"label":"PostNL"}]}
```

**The AI never writes coordinates.** A card names places, and the widget looks them up in the app: `GET rest/places/v1/places?names=…` (`ServiceDesk.PlacesApi`, session-authenticated, `mdlsource/22-places-map.mdl`). The places are the 16 towns and hubs the carrier's scans name, seeded at startup (`SUB_Place_Seed`). A name the app does not know is listed under the map instead of drawn. Card text goes into tooltips as text, never as HTML.

**Tiles:** Esri's Gray Canvas basemap, dark or light to match the theme, with its label layer. It needs no key, only attribution. CARTO's basemaps were the first choice, but they now draw "API KEY REQUIRED" over every tile without a key.

## 3D product viewer

Bikes from the product graph can be shown in 3D, with their parts highlighted (`widgets-src/shared/model/`, three.js). There are two places:

- **In the chat:** a model card such as `{"type":"model","title":"The battery on your EB-200","ref":"EB-200","highlight":["BAT-418"]}`. The card's tone sets the highlight colour: teal, amber for a warning, red for critical (a recall that affects the customer's unit).
- **In the Product explorer:** a **Graph | 3D** switch shows the last bike selected in the graph. Selecting a part in the graph highlights it on the bike, and clicking a part on the bike selects it in the graph.

The bike is assembled from the app's **bill of materials**, not from a model file and not from rules in code (`mdlsource/26-bike-bom.mdl`):
- **Mount slots** are named points on each bike's frame, with a fit size where one matters. Examples: the down tube (battery), the rear hub or bottom bracket (motor), the seat tube (27.2 or 30.9 mm), the rear rack mount and the handlebar. A bike without a rack mount has no rear rack slot.
- **BOM lines** say what a bike is built with: **fitted** parts it ships with (the graph's "has component") and **standard** parts (tyres, tubes, disc or rim brakes, seat post), with quantities.
- **Part models** say where a part mounts, the fit size it needs, which way it moves when the bike is exploded, and its shape. The shape is a few primitives (box, cylinder, torus, dome) with colour and finish, placed relative to the slot.
- The viewer gets all of this in one call, `GET rest/productgraph/v1/models/{ref}` (`JA_BikeModel_Json`, with the user's own access), and builds the bike from it (`widgets-src/shared/model/bike.ts`). A new part needs data, not code.
- **What fits:** parts and accessories that are compatible with the bike appear faintly under **Show what fits**.
- **What the bike cannot take** is listed under the viewer with the reason: a part for a mount the bike does not have ("this bike has no rear rack mount"), or another fit size ("needs 27.2 mm; this bike's seat tube is 30.9 mm").
- **The graph has the BOM too:** `shop:hasComponent` (fitted), `shop:hasStandardPart`, `shop:mountPoint`, `shop:mountsAt` and `shop:fitDiameterMm`, so the AI's `sparql_query` can ask which bikes have a rack mount or which seat post fits.

The seed is generated from `tools/product-catalog/bike_models.py`, which holds the geometry of the three demo bikes; `mdlsource/26b-bike-bom-seed.mdl` is its output. The frame, wheels and controls are still drawn in code. They are the same for every bike and are not parts.

A highlight names parts. Only parts the graph links to that bike can light up, and anything else is listed under the viewer. An **Exploded** slider pulls the parts apart, hovering a part names it, and clicking a part shows its details.

## More in the chat: actions, people and proactive notices

Eleven additions to the chat, most of them in the rich-text widget (`widgets-src/ChatRichText`) and a new companion widget (`widgets-src/ChatCompanion`):

- **Follow-up suggestions.** An answer can end with a `suggestions` block (a JSON array of short questions). It shows as chips; clicking one sends it. Only the latest answer's chips are shown.
- **Comparison card.** `{"type":"compare","refs":["EB-200","EB-500"]}` fetches both products' specifications from the graph API. It shows them side by side, marks the rows that differ, and links each product to the 3D view.
- **Rate answers.** Thumbs up and down under every answer store an **AnswerRating** with the question and the answer as they were (`mdlsource/12b-answer-ratings.mdl`). Staff see them under **Answer ratings**, and can filter on "Not helpful".
- **Read aloud.** A speaker button under each answer reads it with the browser's speech synthesis.
- **Action buttons with mini forms.** An order card can carry up to two `actions`: start a return, report a problem, or book a service appointment. Each opens a small form, filled in from the card, that the customer checks and sends. The app then does the work through `POST rest/chatactions/v1/actions` (`mdlsource/23-chat-actions.mdl`). The model never acts on its own.
- **Service appointments.** The appointment form lists free weekday slots for the next two weeks (`GET …/slots`). Booking creates a **ServiceAppointment** for a delivered order. Staff see them under **Service appointments**.
- **Policy citations.** A policy card quotes the returns, delivery or warranty policy. Each quote is looked up in the policy documents (`GET …/cite`) and shown with its surrounding passage. A quote that is not in the documents is labelled as such.
- **Photo checks.** The camera button in the message box opens a popup to send a photo about an order (`mdlsource/22b-chat-photos.mdl`). The document agent describes what it shows. The answer shows the photo, the description and a **Report a problem** action, whose ticket gets the photo as an attachment.
- **Voice input.** The microphone button types what the customer says into the message box, using the browser's speech recognition. The customer still sends it. The button is hidden in browsers without speech recognition.
- **Talk to a person** (`mdlsource/07b-chat-handoff.mdl`). The headset button, or asking in words ("I want to talk to a person"), puts the chat in the staff queue, **Live chats**:
  - A support agent opens it, reads the conversation so far and replies. The reply appears in the customer's chat under their name (the demo agent is Sam de Wit).
  - While a person has the chat, the assistant does not answer: the action microflow (`08-chat.mdl`) stores the customer's message and skips the model.
  - **Hand back to the assistant** returns the chat to the model.
  - Both sides see new messages within a few seconds. The ChatCompanion widget runs a refresh microflow every few seconds while the page is visible, and it refreshes only a message that arrived in the last few seconds.
- **Proactive delay notices** (`mdlsource/16b-chat-delay-notices.mdl`). After every shipment sync (at startup, then every 15 minutes), a problem scan from the carrier is posted into the customer's latest chat, unasked. This covers a delay, or a parcel held at the depot, on a parcel still on its way. The post has an order card with the scans and follow-up questions. Each scan is posted once (`ChatNotice`). Staff see what was sent under **Delivery notices**, and can check the carrier at once with **Check parcels now**.

## Wiki: a knowledge base of linked pages

Besides the vector knowledge base, the policy knowledge lives in a **wiki**: markdown pages that link to each other with `[[slug]]`. An AI curator writes and maintains them, and a person approves every change (the "LLM wiki" approach). Everything is in `mdlsource/06c-wiki.mdl`; the curator agent is in `07-agents.mdl`.

- **Pages** (`WikiPage`) have a slug, title, one-line summary, tags and a markdown body. Each page view shows the pages it links to and the pages that link to it. Menu: **Wiki**.
- **Compile policy documents** (staff) gives the policy documents and the current wiki to the **WikiCuratorAgent**. It answers with whole new or updated pages as JSON, and each becomes a proposed **WikiRevision**.
- **Check the wiki** (staff, and every Monday at 06:17) asks the same agent for contradictions, missing links and duplicated text, and to propose fixes.
- **Every change is reviewed.** The **WF_WikiReview** workflow puts each proposal in **My tasks**. The task page shows the page as it is now next to the proposed version, which the reviewer can correct before publishing. The **Changes and runs** page logs every proposal, decision and curator run.
- **The assistant reads the wiki** with four tools:
  - **WikiIndex**: every page with its summary;
  - **WikiSearch**: PostgreSQL full-text search, see below;
  - **WikiRead**: a page, with its links and backlinks;
  - **WikiProposeEdit**: staff only, after approval in the chat.

  For policy questions it reads the index, opens the pages it needs, and quotes them in a policy card. The citation check finds the quote on the wiki page itself and labels it "Wiki: <page>". The vector knowledge base remains a fallback.
- **Over MCP:** both MCP servers (`/servicedesk/mcp` with app-account headers, `/servicedesk-oauth/mcp` with OAuth) publish the wiki to any MCP client: Claude Code, Claude Desktop, or another agent. That makes it a shared second brain, with the app's sign-in, access rules and review step.
  - Tools: `wiki_index`, `wiki_search`, `wiki_read`, and `wiki_propose_edit`. Proposing is for staff only; customers are refused. A proposal goes through the same review and is logged as coming from "MCP".
  - Prompt: `wiki_answer`, which starts from the index and says how to use the tools.
  - Live test: `python3 tests-live/mcp/wiki_test.py`.
- **Search is PostgreSQL full-text search** in the app's own database. A Java action (`JA_Wiki_SearchFullText`) borrows the request's connection from the runtime's pool (`Core.dataStorage().executeWithConnection`) and runs one parameterized query. So there is no extra role, password or connector, and it works wherever the app runs on PostgreSQL, Mendix Cloud included.
  - **Stemming:** "refunding" finds the refunds page.
  - **Weighting:** title and tags count most, then the summary, then the body.
  - **Any word matches:** pages that match more words, and heavier ones, rank first.
  - **Snippets:** `ts_headline` returns one with the matches in bold. The wiki page has a search box with these results, and the chat and MCP tools get the snippets too.
  - **Index:** a GIN index on the same expression is created at startup if it is missing (`JA_Wiki_EnsureSearchIndex`).
  - **Fallback:** on another database, or when full-text search finds nothing (a partial word), search falls back to a word match. Results say which search found them.
- **A new environment starts with an empty wiki:** press **Compile policy documents** once and approve the proposals.
