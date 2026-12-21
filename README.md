# MCP Server Demo — Java / Spring Boot

A production-shaped [Model Context Protocol](https://modelcontextprotocol.io) (MCP)
server that lets an AI assistant (Claude, or any MCP client) safely query a
product-inventory system through **tools** — over HTTP, with authentication,
input validation and an audit trail on every call.

I've built MCP servers for production enterprise use (Java, tools over HTTP,
OAuth-secured). The pattern: the product is multiple services behind
controllers, and the MCP layer calls **only the controllers** — never the
services or database directly. Each tool's description and prompt define
exactly what that tool may do, so the AI gets scoped, least-privilege access
instead of access to everything, with agent orchestration on top. This repo
is a small, clean, public version of that pattern so
you can see exactly how I structure one. The protocol layer is hand-rolled
JSON-RPC 2.0 — no magic — because the interesting engineering in MCP is not
the framing, it's the **trust boundary**: who may call what, with which
arguments, and what record is kept.

## What is MCP, in 30 seconds?

MCP is an open protocol that standardises how AI assistants connect to
external tools and data. Instead of pasting your database into a prompt, you
run an MCP server that advertises typed tools (`tools/list`); the assistant
discovers them, and calls them (`tools/call`) when a question needs real data.
The server — your code — decides what is exposed, validates every argument,
and can refuse anything outside its rules.

## Architecture

```
┌────────────────┐   JSON-RPC 2.0 over HTTP    ┌──────────────────────────────┐
│  AI assistant  │ ───────────────────────────▶ │  BearerTokenFilter           │
│  (MCP client)  │   Authorization: Bearer …    │  (constant-time compare)     │
└────────────────┘                              └──────────────┬───────────────┘
                                                               ▼
                                                ┌──────────────────────────────┐
                                                │  McpController  POST /mcp    │
                                                │  McpDispatcher               │
                                                │  initialize · ping           │
                                                │  tools/list · tools/call     │
                                                └──────────────┬───────────────┘
                                                               ▼
                                    ┌────────────────────────────────────────────┐
                                    │  Tools (read-only, validated)              │
                                    │  list_products      get_product            │
                                    │  search_products    low_stock_report       │
                                    └──────────────┬─────────────────────────────┘
                                                   ▼
                                    ┌────────────────────────────────────────────┐
                                    │  InventoryRepository                       │
                                    │  (in-memory demo data; swap for JPA/REST)  │
                                    └────────────────────────────────────────────┘

        Every tools/call ──▶ AuditLogger: tool, SHA-256(args), duration, outcome
```

Packages mirror the boundaries: `protocol/` (JSON-RPC + dispatch),
`tools/` (tool definitions + validation), `security/` (auth filter),
`audit/` (call trail).

## Tools

| Tool | Arguments | What it does |
|---|---|---|
| `list_products` | `category?` | List inventory, optionally filtered by category |
| `get_product` | `sku` | One product by SKU, e.g. `KB-1001` |
| `search_products` | `query` | Case-insensitive search over name / category / SKU |
| `low_stock_report` | `threshold?` (default 10) | Products at or below a stock threshold |

All tools are **read-only by design**. An assistant should not be able to
mutate stock because a prompt told it to. Bad input returns a structured
tool error (`isError: true`) with a message the model can act on, e.g.
*"No product with SKU 'NOPE-1'. Call list_products to see valid SKUs."*

## Quickstart

### Node reference implementation (zero setup)

A mirror of the same server in plain Node (no dependencies), so you can try
it immediately:

```bash
cd demo-node
node server.js          # listens on http://localhost:8080/mcp
node smoke-test.js      # in another terminal: full protocol smoke test
```

### Java / Spring Boot (the main implementation)

Requires Java 17+ and Maven:

```bash
MCP_AUTH_TOKEN=dev-token-change-me mvn spring-boot:run
# or: mvn package && MCP_AUTH_TOKEN=... java -jar target/mcp-demo-java-1.0.0.jar
```

### Docker

```bash
docker build -t mcp-demo-java .
docker run -p 8080:8080 -e MCP_AUTH_TOKEN=dev-token-change-me mcp-demo-java
```

### Try it with curl

```bash
# Handshake
curl -s localhost:8080/mcp \
  -H 'Content-Type: application/json' \
  -H 'Authorization: Bearer dev-token-change-me' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'

# Discover tools
curl -s localhost:8080/mcp \
  -H 'Content-Type: application/json' \
  -H 'Authorization: Bearer dev-token-change-me' \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list"}'

# Call a tool
curl -s localhost:8080/mcp \
  -H 'Content-Type: application/json' \
  -H 'Authorization: Bearer dev-token-change-me' \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call",
       "params":{"name":"low_stock_report","arguments":{"threshold":5}}}'
```

### Connect an MCP client

For a remote HTTP MCP server, point your client at the endpoint with the
bearer token. Example client configuration shape:

```json
{
  "mcpServers": {
    "inventory": {
      "url": "http://localhost:8080/mcp",
      "headers": { "Authorization": "Bearer dev-token-change-me" }
    }
  }
}
```

Then ask the assistant: *"Which products are running low in stock?"* — it
will discover `low_stock_report` and call it.

## Security design

- **Authentication on every request.** `/mcp` requires
  `Authorization: Bearer <token>` (env-configured, constant-time comparison).
  Unauthenticated calls get `401` before any dispatch happens.
- **Least privilege.** Tools are read-only and expose only the fields in the
  dataset. There is no generic "run a query" tool — that is deliberate.
- **Server-side validation.** JSON Schema in `tools/list` is a hint for the
  model, not a boundary. Every argument is type- and range-checked in code.
- **Audit trail.** Every `tools/call` logs tool name, SHA-256 of arguments
  (never raw arguments — they may contain customer data), duration and
  outcome. When someone asks "what did the AI do?", there is an answer.
- **No internals leaked.** Protocol errors are clean JSON-RPC errors;
  stack traces stay in server logs.

### What a production version adds

This demo is intentionally small. For a real deployment I would add:

1. **OAuth2 resource server** — validate JWTs from your identity provider
   (instead of a shared token), map scopes to tools
   (`inventory:read` here; any future write tool behind its own scope plus
   human approval).
2. **RBAC / per-tenant filtering** — the caller's identity scopes which
   rows a tool may return.
3. **Real persistence** — swap `InventoryRepository` for JPA/PostgreSQL or
   a client to your existing internal API. The tools don't change.
4. **Rate limiting + request size caps**, structured audit shipping to your
   log platform, and metrics per tool.
5. **Write tools with guardrails** — idempotency keys, dry-run/confirm
   flows, and approval for anything irreversible.

## Tests

```bash
mvn test               # JUnit: protocol dispatch + tool validation
cd demo-node && node smoke-test.js   # end-to-end protocol smoke test
```

## Author

**Vansham Aggarwal** — Java full-stack + MCP server developer
(Spring Boot, React, SQL, AI tool integration).
Portfolio: https://vanshamaggarwal.vercel.app/

**Hire me:** I build MCP servers that connect Claude/AI assistants to your
APIs and databases — tool design, OAuth, validation, audit logging,
deployment. Available ~10 hrs/week at $18/hr, happy to start with a small
paid test task. Reach me via my portfolio site.

## License

MIT — see [LICENSE](LICENSE).
