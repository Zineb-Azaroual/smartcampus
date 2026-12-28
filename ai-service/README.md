# SmartCampus AI Service

Independent FastAPI microservice for the SmartCampus chatbot.

## Current capabilities

- `GET /health` for service health and metadata.
- `POST /api/v1/chat` for multi-turn text chat using Gemini.
- Conversation management with in-memory history:
  - `POST /api/v1/conversations`
  - `GET /api/v1/conversations/{conversation_id}`
  - `DELETE /api/v1/conversations/{conversation_id}`
- Provider-independent chat orchestration in `app/services/chat.py`.
- Isolated Gemini adapter in `app/llm/gemini.py`.
- Spring Boot gateway integration with authenticated, per-user conversation ownership.
- Optional Docker Compose deployment on the internal Compose network.

Conversation persistence and RAG are intentionally not implemented yet.

## Verified Gemini integration

Verified against official Google documentation on 2026-12-26:

- Model ID: `gemini-helium`
- Text generation: supported (`text` input and output)
- REST endpoint: `POST https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent`
- Authentication: `x-goog-api-key` request header
- Response text: `candidates[0].content.parts[].text`
- Free-tier availability and limits depend on the AI Studio project.

Google currently labels `generateContent` as the legacy API and recommends the Interactions API for new projects. Phase 2 deliberately uses the simpler stateless `generateContent` contract. If migration is needed later, only the Gemini adapter should change.

## Local setup

From `ai-service/`:

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements-dev.txt
cp .env.example .env
```

Set `AI_SERVICE_GEMINI_API_KEY` in `.env` to a Google AI Studio key. Never commit `.env` or a real key.

Google AI Studio currently issues `AQ.` authorization keys; these use the same `x-goog-api-key` header. Newly created auth keys can take up to one minute to activate, so an immediate `401` may succeed after a short wait.

## Run

```bash
.venv/bin/uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload
```

- Health check: <http://127.0.0.1:8000/health>
- Interactive API docs: <http://127.0.0.1:8000/docs>

## Chat API

Start a new conversation by omitting `conversation_id`:

```bash
curl -X POST http://127.0.0.1:8000/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message":"What can I ask SmartCampus?"}'
```

Success response:

```json
{
  "reply": "Hello from the assistant",
  "model": "gemini-helium",
  "conversation_id": "3b6a5f2e-2a1d-4f7e-9d7d-0c1f0e6e9d10"
}
```

Continue the conversation with the returned ID:

```bash
curl -X POST http://127.0.0.1:8000/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message":"Tell me more","conversation_id":"3b6a5f2e-2a1d-4f7e-9d7d-0c1f0e6e9d10"}'
```

Request message: required, whitespace-trimmed, 1 to 4000 characters.
`conversation_id`: optional UUID. If omitted, a new conversation is created. If supplied, it must be a valid existing conversation ID.

### Conversation management

- `POST /api/v1/conversations` creates an empty conversation and returns `201`:
  ```json
  {
    "conversation_id": "3b6a5f2e-2a1d-4f7e-9d7d-0c1f0e6e9d10",
    "messages": [],
    "message_count": 0
  }
  ```
- `GET /api/v1/conversations/{conversation_id}` returns the stored `user`/`assistant` messages in order.
- `DELETE /api/v1/conversations/{conversation_id}` deletes the conversation and returns `204`.
- Unknown but valid UUIDs return `404 conversation_not_found`. Invalid UUIDs return `422`.

Error response format:

```json
{
  "error": {
    "code": "rate_limit_exceeded",
    "message": "The AI provider rate limit was reached. Please try again later."
  }
}
```

| HTTP status | Error code | Meaning |
|---|---|---|
| `404` | `conversation_not_found` | Requested conversation does not exist |
| `422` | FastAPI validation format | Invalid request body or conversation ID |
| `429` | `rate_limit_exceeded` | Gemini RPM, TPM, or RPD limit was reached |
| `502` | `upstream_error` | Gemini failed or returned unusable content |
| `503` | `service_unavailable` | Gemini API key is missing |
| `504` | `gateway_timeout` | Gemini exceeded the configured timeout |

When Gemini provides retry information, the `429` response includes a `Retry-After` header in seconds.

## Conversation behavior

- Conversations and their messages are stored in memory for the lifetime of the process. They are lost on restart and are not shared across workers.
- The system prompt is not stored as conversation history. Each provider request contains the system prompt, up to `AI_SERVICE_CONVERSATION_HISTORY_LIMIT` previous stored messages, and the new user message.
- Stored messages are capped at `AI_SERVICE_CONVERSATION_MAX_MESSAGES`; the oldest complete user/assistant turns are dropped when the cap is exceeded. Odd caps are rounded down to keep complete turns.
- The number of stored conversations is capped at `AI_SERVICE_CONVERSATION_MAX_CONVERSATIONS`; the least recently used conversation is evicted when the cap is exceeded.
- Concurrent turns on the same conversation are serialized so history is not overwritten. Different conversations can proceed in parallel.
- A failed provider request does not modify stored conversation history.
- Conversations are isolated by UUID.

## Spring Boot gateway

Spring Boot is the only frontend-facing entry point. The FastAPI service stays internal and the gateway exposes these authenticated routes on `/api` (Bearer token required):

| Method | Route | Description |
|---|---|---|
| `POST` | `/api/chat` | Forward `{"message": "...", "conversation_id": "<optional UUID>"}` to FastAPI chat |
| `POST` | `/api/conversations` | Create an empty conversation (`201`) |
| `GET` | `/api/conversations/{conversation_id}` | Fetch stored conversation history |
| `DELETE` | `/api/conversations/{conversation_id}` | Delete a conversation (`204`) |

Gateway behavior:

- Response shapes match the FastAPI contract (`conversation_id`, `messages`, `message_count`, `reply`, `model`).
- Conversation ownership is tracked in memory in Spring Boot from the authenticated `CurrentUser.id()`. A conversation created by one user cannot be read, continued, or deleted by another user (both cases return `404`).
- `SC_AI_SERVICE_URL` configures the internal AI service base URL (default `http://localhost:8000` locally).
- `SC_AI_CONNECT_TIMEOUT_MS` (default `3000`) and `SC_AI_READ_TIMEOUT_MS` (default `70000`) configure HTTP timeouts. Keep the read timeout above `AI_SERVICE_LLM_TIMEOUT_SECONDS` so the AI service can return its own `504`.
- Upstream mappings: AI timeout/unavailable/5xx become `504`/`503`/`504`/`502` as appropriate; AI `404` becomes `404 Conversation introuvable.`; AI `429` becomes `429`; invalid upstream payloads become `502`. Errors remain `{"error": "..."}`.
- Ownership tracking is process-local: it is lost on Spring Boot restart and not shared across instances, matching the current in-memory AI conversation store.

## Docker Compose

From the repository root, export `AI_SERVICE_GEMINI_API_KEY` (or put it in a root `.env`, never committed) and run:

```bash
docker compose up -d --build
```

Compose runs `postgres` (healthcheck `pg_isready`), `ai-service` (internal-only port `8000`, healthcheck `/health`), and `app` (depends on both healthy services). Only Spring Boot (`8081`) and PostgreSQL (`5433`, for local tools) are published to the host. The Spring Boot container reaches FastAPI at `http://ai-service:8000` over the Compose network; the Gemini key is passed only to `ai-service` at runtime.

## Provider behavior

- The timeout covers connection, read, write, and pool waits and defaults to 60 seconds.
- Upstream `429` responses are returned as `429`; they are not retried automatically.
- There is no fallback model, fallback provider, or paid fallback. One chat request makes at most one provider request.
- Gemini Helium defaults to high thinking; this service uses `minimal` by default for fast chat and lower token use. Both the thinking level and output-token cap are configurable.
- Provider error details are not returned to API callers. The service logs the provider HTTP status and sanitized error code, status, reason, and message with API keys redacted. It does not log request headers, API keys, or prompt contents.
- API tests use fake clients and mocked HTTP transports. They make no real network calls and consume no Gemini quota.

## Configuration

Settings are loaded from environment variables with the `AI_SERVICE_` prefix, falling back to `.env` and then defaults.

| Variable | Default | Purpose |
|---|---|---|
| `AI_SERVICE_ENVIRONMENT` | `development` | `development`, `test`, or `production` |
| `AI_SERVICE_HOST` | `127.0.0.1` | Local bind address used when running Uvicorn |
| `AI_SERVICE_PORT` | `8000` | Local service port |
| `AI_SERVICE_APP_NAME` | `SmartCampus AI Service` | Service name shown in metadata and health responses |
| `AI_SERVICE_APP_VERSION` | `0.2.0` | Service version shown in metadata and health responses |
| `AI_SERVICE_GEMINI_API_KEY` | unset | Google AI Studio API key; required for chat |
| `AI_SERVICE_GEMINI_API_BASE_URL` | `https://generativelanguage.googleapis.com/v1beta` | Gemini REST API base URL |
| `AI_SERVICE_LLM_MODEL` | `gemini-helium` | Gemini model identifier |
| `AI_SERVICE_LLM_TIMEOUT_SECONDS` | `60` | Provider request timeout, greater than 0 and at most 120 |
| `AI_SERVICE_LLM_MAX_OUTPUT_TOKENS` | `2048` | Maximum generated tokens, including thinking tokens |
| `AI_SERVICE_LLM_THINKING_LEVEL` | `minimal` | `minimal`, `low`, `medium`, `high`, or `xhigh` |
| `AI_SERVICE_CONVERSATION_HISTORY_LIMIT` | `20` | Maximum previous stored messages included in a provider request (1-1000) |
| `AI_SERVICE_CONVERSATION_MAX_MESSAGES` | `100` | Maximum stored messages per conversation; oldest complete turns are dropped (2-1000) |
| `AI_SERVICE_CONVERSATION_MAX_CONVERSATIONS` | `500` | Maximum stored conversations; least recently used is evicted (1-100000) |

## Test

```bash
.venv/bin/pytest
```

## Sources

- <https://ai.google.dev/gemini-api/docs/models/gemini-helium>
- <https://ai.google.dev/gemini-api/docs/generate-content/get-started>
- <https://ai.google.dev/api/generate-content>
- <https://ai.google.dev/gemini-api/docs/whats-new-gemini-helium>
- <https://ai.google.dev/gemini-api/docs/troubleshooting>
