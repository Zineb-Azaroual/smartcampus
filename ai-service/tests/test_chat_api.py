import json
import logging
from uuid import UUID, uuid4

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.llm.base import ChatRole
from app.llm.errors import (
    LLMConfigurationError,
    LLMProviderError,
    LLMRateLimitError,
    LLMTimeoutError,
)
from app.llm.gemini import GeminiLLMClient
from app.main import create_app
from app.services.chat import SYSTEM_PROMPT
from tests.fakes import FakeLLMClient


def make_settings(**overrides: object) -> Settings:
    values: dict[str, object] = {
        "environment": "test",
        "gemini_api_key": None,
    }
    values.update(overrides)
    return Settings(_env_file=None, **values)


def test_chat_returns_reply_from_injected_provider() -> None:
    fake = FakeLLMClient(reply="Welcome to SmartCampus.", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json={"message": "  Hello  "})

    assert response.status_code == 200
    body = response.json()
    conversation_id = body.pop("conversation_id")
    assert UUID(conversation_id)
    assert body == {
        "reply": "Welcome to SmartCampus.",
        "model": "gemini-helium",
    }
    assert len(fake.calls) == 1
    assert [(m.role, m.content) for m in fake.calls[0]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Hello"),
    ]


def test_multiple_turns_include_previous_messages_in_same_conversation() -> None:
    fake = FakeLLMClient(reply="Fake reply", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        first = client.post("/api/v1/chat", json={"message": "Hello"})
        assert first.status_code == 200
        conversation_id = first.json()["conversation_id"]

        second = client.post(
            "/api/v1/chat",
            json={
                "message": "Follow up",
                "conversation_id": conversation_id,
            },
        )
        conversation = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )

    assert second.status_code == 200
    assert second.json() == {
        "reply": "Fake reply",
        "model": "gemini-helium",
        "conversation_id": conversation_id,
    }
    assert [(m.role, m.content) for m in fake.calls[0]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Hello"),
    ]
    assert [(m.role, m.content) for m in fake.calls[1]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Hello"),
        (ChatRole.ASSISTANT, "Fake reply"),
        (ChatRole.USER, "Follow up"),
    ]
    assert conversation.status_code == 200
    assert conversation.json() == {
        "conversation_id": conversation_id,
        "messages": [
            {"role": "user", "content": "Hello"},
            {"role": "assistant", "content": "Fake reply"},
            {"role": "user", "content": "Follow up"},
            {"role": "assistant", "content": "Fake reply"},
        ],
        "message_count": 4,
    }


def test_conversations_are_isolated() -> None:
    fake = FakeLLMClient(reply="Fake reply", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        alpha = client.post("/api/v1/chat", json={"message": "Alpha one"})
        alpha_id = alpha.json()["conversation_id"]
        beta = client.post("/api/v1/conversations")
        beta_id = beta.json()["conversation_id"]

        beta_reply = client.post(
            "/api/v1/chat",
            json={"message": "Beta one", "conversation_id": beta_id},
        )
        alpha_reply = client.post(
            "/api/v1/chat",
            json={"message": "Alpha two", "conversation_id": alpha_id},
        )
        alpha_conversation = client.get(
            f"/api/v1/conversations/{alpha_id}"
        )
        beta_conversation = client.get(
            f"/api/v1/conversations/{beta_id}"
        )

    assert beta_reply.status_code == 200
    assert alpha_reply.status_code == 200
    assert [(m.role, m.content) for m in fake.calls[1]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Beta one"),
    ]
    assert [(m.role, m.content) for m in fake.calls[2]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Alpha one"),
        (ChatRole.ASSISTANT, "Fake reply"),
        (ChatRole.USER, "Alpha two"),
    ]
    assert [m["content"] for m in alpha_conversation.json()["messages"]] == [
        "Alpha one",
        "Fake reply",
        "Alpha two",
        "Fake reply",
    ]
    assert [m["content"] for m in beta_conversation.json()["messages"]] == [
        "Beta one",
        "Fake reply",
    ]


def test_history_limit_limits_previous_messages_sent_to_provider() -> None:
    fake = FakeLLMClient(reply="Fake reply", model="gemini-helium")
    app = create_app(
        make_settings(
            conversation_history_limit=2,
            conversation_max_messages=10,
        ),
        llm_client=fake,
    )

    with TestClient(app) as client:
        first = client.post("/api/v1/chat", json={"message": "One"})
        conversation_id = first.json()["conversation_id"]
        client.post(
            "/api/v1/chat",
            json={"message": "Two", "conversation_id": conversation_id},
        )
        client.post(
            "/api/v1/chat",
            json={"message": "Three", "conversation_id": conversation_id},
        )
        conversation = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )

    assert [(m.role, m.content) for m in fake.calls[2]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Two"),
        (ChatRole.ASSISTANT, "Fake reply"),
        (ChatRole.USER, "Three"),
    ]
    assert conversation.json()["message_count"] == 6


def test_max_messages_limit_trims_oldest_stored_messages() -> None:
    fake = FakeLLMClient(reply="Fake reply", model="gemini-helium")
    app = create_app(
        make_settings(
            conversation_history_limit=10,
            conversation_max_messages=2,
        ),
        llm_client=fake,
    )

    with TestClient(app) as client:
        first = client.post("/api/v1/chat", json={"message": "One"})
        conversation_id = first.json()["conversation_id"]
        client.post(
            "/api/v1/chat",
            json={"message": "Two", "conversation_id": conversation_id},
        )
        client.post(
            "/api/v1/chat",
            json={"message": "Three", "conversation_id": conversation_id},
        )
        conversation = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )

    assert [(m.role, m.content) for m in fake.calls[2]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Two"),
        (ChatRole.ASSISTANT, "Fake reply"),
        (ChatRole.USER, "Three"),
    ]
    assert conversation.json() == {
        "conversation_id": conversation_id,
        "messages": [
            {"role": "user", "content": "Three"},
            {"role": "assistant", "content": "Fake reply"},
        ],
        "message_count": 2,
    }


def test_unknown_conversation_id_returns_safe_404_without_provider_call() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)
    conversation_id = str(uuid4())

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={"message": "Hello", "conversation_id": conversation_id},
        )

    assert response.status_code == 404
    assert response.json() == {
        "error": {
            "code": "conversation_not_found",
            "message": "The requested conversation was not found.",
        }
    }
    assert fake.calls == []


def test_invalid_conversation_id_in_chat_request_is_rejected() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={"message": "Hello", "conversation_id": "not-a-uuid"},
        )

    assert response.status_code == 422
    assert fake.calls == []


def test_failed_provider_turn_does_not_change_conversation_history() -> None:
    fake = FakeLLMClient(reply="First reply", model="gemini-helium")
    app = create_app(
        make_settings(conversation_history_limit=10),
        llm_client=fake,
    )

    with TestClient(app) as client:
        created = client.post("/api/v1/conversations")
        conversation_id = created.json()["conversation_id"]
        first = client.post(
            "/api/v1/chat",
            json={"message": "First", "conversation_id": conversation_id},
        )
        assert first.status_code == 200

        fake.error = LLMProviderError("provider detail")
        failed = client.post(
            "/api/v1/chat",
            json={"message": "Failed", "conversation_id": conversation_id},
        )
        assert failed.status_code == 502

        conversation_after_failure = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )

        fake.error = None
        retry = client.post(
            "/api/v1/chat",
            json={"message": "Retry", "conversation_id": conversation_id},
        )

    assert conversation_after_failure.json()["messages"] == [
        {"role": "user", "content": "First"},
        {"role": "assistant", "content": "First reply"},
    ]
    assert retry.status_code == 200
    assert [(m.role, m.content) for m in fake.calls[-1]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "First"),
        (ChatRole.ASSISTANT, "First reply"),
        (ChatRole.USER, "Retry"),
    ]


@pytest.mark.parametrize("message", ["", "   ", "x" * 4001])
def test_chat_rejects_invalid_message(message: str) -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json={"message": message})

    assert response.status_code == 422
    assert fake.calls == []


def test_missing_message_is_rejected() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json={})

    assert response.status_code == 422
    assert fake.calls == []


def test_missing_api_key_returns_service_unavailable_without_provider_call() -> None:
    app = create_app(make_settings())

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json={"message": "Hello"})

    assert response.status_code == 503
    assert response.json() == {
        "error": {
            "code": "service_unavailable",
            "message": "AI chat is not configured.",
        }
    }


@pytest.mark.parametrize(
    ("error", "status_code", "code", "message", "headers"),
    [
        (
            LLMRateLimitError(retry_after_seconds=17),
            429,
            "rate_limit_exceeded",
            "The AI provider rate limit was reached. Please try again later.",
            {"Retry-After": "17"},
        ),
        (
            LLMRateLimitError(),
            429,
            "rate_limit_exceeded",
            "The AI provider rate limit was reached. Please try again later.",
            {},
        ),
        (
            LLMTimeoutError("provider detail"),
            504,
            "gateway_timeout",
            "The AI provider took too long to respond.",
            {},
        ),
        (
            LLMProviderError("provider detail"),
            502,
            "upstream_error",
            "The AI provider could not produce a response.",
            {},
        ),
        (
            LLMConfigurationError("provider detail"),
            503,
            "service_unavailable",
            "AI chat is not configured.",
            {},
        ),
    ],
)
def test_provider_errors_are_mapped_to_safe_http_responses(
    error: Exception,
    status_code: int,
    code: str,
    message: str,
    headers: dict[str, str],
) -> None:
    fake = FakeLLMClient(error=error)
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json={"message": "Hello"})

    assert response.status_code == status_code
    assert response.json() == {"error": {"code": code, "message": message}}
    assert "provider detail" not in response.text
    for name, value in headers.items():
        assert response.headers[name] == value


def test_mocked_provider_401_is_mapped_to_safe_502_and_logged_without_secret(
    caplog: pytest.LogCaptureFixture,
) -> None:
    api_key = "AQ.test-secret-key-123"

    def handler(request: httpx2.Request) -> httpx2.Response:
        return httpx2.Response(
            401,
            json={
                "error": {
                    "code": 401,
                    "message": f"API key {api_key} is not valid. key={api_key}",
                    "status": "UNAUTHENTICATED",
                    "details": [
                        {"reason": "ACCESS_TOKEN_TYPE_UNSUPPORTED"}
                    ],
                }
            },
            request=request,
        )

    settings = Settings(
        _env_file=None,
        environment="test",
        gemini_api_key=api_key,
    )
    provider = GeminiLLMClient(
        api_key=api_key,
        model=settings.llm_model,
        base_url=settings.gemini_api_base_url,
        transport=httpx2.MockTransport(handler),
    )
    app = create_app(settings, llm_client=provider)

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with TestClient(app) as client:
            response = client.post("/api/v1/chat", json={"message": "Hello"})

    assert response.status_code == 502
    assert response.json() == {
        "error": {
            "code": "upstream_error",
            "message": "The AI provider could not produce a response.",
        }
    }
    assert api_key not in response.text
    assert "http_status=401" in caplog.text
    assert "provider_status=UNAUTHENTICATED" in caplog.text
    assert "provider_reason=ACCESS_TOKEN_TYPE_UNSUPPORTED" in caplog.text
    assert "provider_message=" in caplog.text
    assert "[REDACTED]" in caplog.text
    assert api_key not in caplog.text


def test_mocked_gemini_requests_include_previous_conversation_messages() -> None:
    api_key = "test-api-key"
    captured_bodies: list[dict[str, object]] = []
    replies = ["First answer", "Second answer"]

    def handler(request: httpx2.Request) -> httpx2.Response:
        captured_bodies.append(json.loads(request.content))
        reply = replies[len(captured_bodies) - 1]
        return httpx2.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "role": "model",
                            "parts": [{"text": reply}],
                        },
                        "finishReason": "STOP",
                    }
                ]
            },
            request=request,
        )

    settings = make_settings(gemini_api_key=api_key)
    provider = GeminiLLMClient(
        api_key=api_key,
        model=settings.llm_model,
        base_url=settings.gemini_api_base_url,
        transport=httpx2.MockTransport(handler),
    )
    app = create_app(settings, llm_client=provider)

    with TestClient(app) as client:
        first = client.post("/api/v1/chat", json={"message": "Hello"})
        conversation_id = first.json()["conversation_id"]
        second = client.post(
            "/api/v1/chat",
            json={
                "message": "Follow up",
                "conversation_id": conversation_id,
            },
        )

    assert first.status_code == 200
    assert second.status_code == 200
    assert second.json() == {
        "reply": "Second answer",
        "model": "gemini-helium",
        "conversation_id": conversation_id,
    }
    assert len(captured_bodies) == 2
    assert captured_bodies[0]["contents"] == [
        {"role": "user", "parts": [{"text": "Hello"}]}
    ]
    assert captured_bodies[0]["systemInstruction"] == {
        "parts": [{"text": SYSTEM_PROMPT}]
    }
    assert captured_bodies[1]["contents"] == [
        {"role": "user", "parts": [{"text": "Hello"}]},
        {"role": "model", "parts": [{"text": "First answer"}]},
        {"role": "user", "parts": [{"text": "Follow up"}]},
    ]
