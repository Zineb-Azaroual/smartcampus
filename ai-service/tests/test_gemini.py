import asyncio
import json
import logging

import httpx2
import pytest

from app.llm.base import ChatMessage, ChatRole
from app.llm.errors import (
    LLMConfigurationError,
    LLMProviderError,
    LLMRateLimitError,
    LLMTimeoutError,
)
from app.llm.gemini import GeminiLLMClient

MESSAGES = [
    ChatMessage(role=ChatRole.SYSTEM, content="Be helpful."),
    ChatMessage(role=ChatRole.USER, content="Hello"),
    ChatMessage(role=ChatRole.ASSISTANT, content="Hi there"),
    ChatMessage(role=ChatRole.USER, content="How are you?"),
]


def test_sends_generate_content_request_and_extracts_reply_text() -> None:
    captured: dict[str, object] = {}

    def handler(request: httpx2.Request) -> httpx2.Response:
        captured["method"] = request.method
        captured["url"] = str(request.url)
        captured["headers"] = dict(request.headers)
        captured["body"] = json.loads(request.content)
        return httpx2.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "role": "model",
                            "parts": [{"text": "I am "}, {"text": "well."}],
                        },
                        "finishReason": "STOP",
                    }
                ],
                "usageMetadata": {"totalTokenCount": 42},
            },
            request=request,
        )

    client = GeminiLLMClient(
        api_key="test-api-key",
        model="gemini-helium",
        base_url="https://generativelanguage.googleapis.com/v1beta/",
        transport=httpx2.MockTransport(handler),
    )

    reply = asyncio.run(client.generate(MESSAGES))

    assert reply == "I am well."
    assert captured["method"] == "POST"
    assert captured["url"] == (
        "https://generativelanguage.googleapis.com/v1beta/models/"
        "gemini-helium:generateContent"
    )
    assert "test-api-key" not in str(captured["url"])
    headers = captured["headers"]
    assert isinstance(headers, dict)
    assert headers["x-goog-api-key"] == "test-api-key"
    assert headers["content-type"] == "application/json"
    assert captured["body"] == {
        "systemInstruction": {"parts": [{"text": "Be helpful."}]},
        "contents": [
            {"role": "user", "parts": [{"text": "Hello"}]},
            {"role": "model", "parts": [{"text": "Hi there"}]},
            {"role": "user", "parts": [{"text": "How are you?"}]},
        ],
        "generationConfig": {
            "maxOutputTokens": 2048,
            "thinkingConfig": {"thinkingLevel": "MINIMAL"},
        },
    }


def test_missing_api_key_fails_before_any_http_request() -> None:
    called = False

    def handler(request: httpx2.Request) -> httpx2.Response:
        nonlocal called
        called = True
        return httpx2.Response(200, request=request)

    client = GeminiLLMClient(
        api_key=None,
        transport=httpx2.MockTransport(handler),
    )

    with pytest.raises(LLMConfigurationError):
        asyncio.run(client.generate(MESSAGES))
    assert called is False


def test_429_is_raised_with_retry_delay_without_retry_or_fallback(
    caplog: pytest.LogCaptureFixture,
) -> None:
    requests: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        requests.append(request)
        return httpx2.Response(
            429,
            json={
                "error": {
                    "code": 429,
                    "message": "Quota exceeded for project.",
                    "status": "RESOURCE_EXHAUSTED",
                    "details": [
                        {
                            "@type": "type.googleapis.com/google.rpc.RetryInfo",
                            "retryDelay": "17.2s",
                        }
                    ],
                }
            },
            request=request,
        )

    client = GeminiLLMClient(
        api_key="test-api-key",
        model="gemini-helium",
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMRateLimitError) as exc_info:
            asyncio.run(client.generate(MESSAGES))

    assert exc_info.value.retry_after_seconds == 18
    assert "test-api-key" not in str(exc_info.value)
    assert len(requests) == 1
    body = json.loads(requests[0].content)
    assert body["systemInstruction"]["parts"][0]["text"] == "Be helpful."
    assert body["contents"][0]["parts"][0]["text"] == "Hello"
    assert "gemini-helium" in str(requests[0].url)
    assert "http_status=429" in caplog.text
    assert "retry_after_seconds=18" in caplog.text
    assert "provider_status=RESOURCE_EXHAUSTED" in caplog.text
    assert "provider_message='Quota exceeded for project.'" in caplog.text
    assert "test-api-key" not in caplog.text


def test_429_prefers_retry_after_header() -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        return httpx2.Response(
            429,
            headers={"Retry-After": "7"},
            json={
                "error": {
                    "details": [
                        {
                            "@type": "type.googleapis.com/google.rpc.RetryInfo",
                            "retryDelay": "60s",
                        }
                    ]
                }
            },
            request=request,
        )

    client = GeminiLLMClient(
        api_key="test-api-key",
        transport=httpx2.MockTransport(handler),
    )

    with pytest.raises(LLMRateLimitError) as exc_info:
        asyncio.run(client.generate(MESSAGES))

    assert exc_info.value.retry_after_seconds == 7


def test_429_without_retry_information_has_no_retry_delay() -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        return httpx2.Response(
            429,
            content=b"not json",
            request=request,
        )

    client = GeminiLLMClient(
        api_key="test-api-key",
        transport=httpx2.MockTransport(handler),
    )

    with pytest.raises(LLMRateLimitError) as exc_info:
        asyncio.run(client.generate(MESSAGES))

    assert exc_info.value.retry_after_seconds is None


def test_timeout_is_translated_to_domain_error(
    caplog: pytest.LogCaptureFixture,
) -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        raise httpx2.ReadTimeout("timed out", request=request)

    client = GeminiLLMClient(
        api_key="test-api-key",
        timeout_seconds=1.5,
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMTimeoutError):
            asyncio.run(client.generate(MESSAGES))

    assert "http_status=" not in caplog.text
    assert "timeout_seconds=1.5" in caplog.text
    assert "error_type=ReadTimeout" in caplog.text
    assert "test-api-key" not in caplog.text


def test_default_timeout_is_sixty_seconds(
    caplog: pytest.LogCaptureFixture,
) -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        raise httpx2.ReadTimeout("timed out", request=request)

    client = GeminiLLMClient(
        api_key="test-api-key",
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMTimeoutError):
            asyncio.run(client.generate(MESSAGES))

    assert "timeout_seconds=60.0" in caplog.text
    assert "error_type=ReadTimeout" in caplog.text


@pytest.mark.parametrize(
    ("status_code", "provider_status", "reason"),
    [
        (400, "INVALID_ARGUMENT", "API_KEY_INVALID"),
        (401, "UNAUTHENTICATED", "ACCESS_TOKEN_TYPE_UNSUPPORTED"),
        (403, "PERMISSION_DENIED", "FREE_TIER_VERIFICATION_REQUIRED"),
        (404, "NOT_FOUND", "MODEL_NOT_FOUND"),
    ],
)
def test_http_client_error_logs_status_and_sanitized_provider_details(
    caplog: pytest.LogCaptureFixture,
    status_code: int,
    provider_status: str,
    reason: str,
) -> None:
    api_key = "AQ.test-secret-key-123"

    def handler(request: httpx2.Request) -> httpx2.Response:
        return httpx2.Response(
            status_code,
            json={
                "error": {
                    "code": status_code,
                    "message": f"Rejected API key {api_key} (key={api_key})",
                    "status": provider_status,
                    "details": [
                        {
                            "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                            "reason": reason,
                        }
                    ],
                }
            },
            request=request,
        )

    client = GeminiLLMClient(
        api_key=api_key,
        model="gemini-helium",
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMProviderError) as exc_info:
            asyncio.run(client.generate(MESSAGES))

    assert str(exc_info.value) == f"Gemini returned HTTP {status_code}."
    assert f"http_status={status_code}" in caplog.text
    assert f"provider_code={status_code}" in caplog.text
    assert f"provider_status={provider_status}" in caplog.text
    assert f"provider_reason={reason}" in caplog.text
    assert "provider_message=" in caplog.text
    assert "[REDACTED]" in caplog.text
    assert api_key not in caplog.text
    assert "Be helpful." not in caplog.text


def test_http_server_error_logs_error_level_and_sanitized_body_excerpt(
    caplog: pytest.LogCaptureFixture,
) -> None:
    api_key = "AQ.test-secret-key-123"

    def handler(request: httpx2.Request) -> httpx2.Response:
        return httpx2.Response(
            500,
            content=(
                f"<html>upstream failure Authorization: Bearer {api_key}</html>"
            ).encode(),
            headers={"content-type": "text/html"},
            request=request,
        )

    client = GeminiLLMClient(
        api_key=api_key,
        model="gemini-helium",
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMProviderError) as exc_info:
            asyncio.run(client.generate(MESSAGES))

    assert str(exc_info.value) == "Gemini returned HTTP 500."
    assert any(record.levelno == logging.ERROR for record in caplog.records)
    assert "http_status=500" in caplog.text
    assert "content_type='text/html'" in caplog.text
    assert "body_excerpt=" in caplog.text
    assert "[REDACTED]" in caplog.text
    assert api_key not in caplog.text


@pytest.mark.parametrize(
    ("response", "expected_log_fragment"),
    [
        (
            httpx2.Response(200, content=b"not json"),
            "invalid JSON response",
        ),
        (
            httpx2.Response(200, json={"candidates": "not-a-list"}),
            "validation_error_count=",
        ),
        (
            httpx2.Response(
                200,
                json={
                    "promptFeedback": {"blockReason": "SAFETY"},
                    "candidates": [],
                },
            ),
            "block_reason=SAFETY",
        ),
        (
            httpx2.Response(
                200,
                json={
                    "candidates": [
                        {
                            "finishReason": "MAX_TOKENS",
                            "content": {"parts": [{"text": "  "}]},
                        }
                    ]
                },
            ),
            "finish_reason=MAX_TOKENS",
        ),
        (
            httpx2.Response(
                200,
                json={"candidates": [{"finishReason": "SAFETY"}]},
            ),
            "finish_reason=SAFETY",
        ),
    ],
)
def test_unusable_success_response_logs_safe_response_metadata(
    caplog: pytest.LogCaptureFixture,
    response: httpx2.Response,
    expected_log_fragment: str,
) -> None:
    api_key = "AQ.test-secret-key-123"

    def handler(request: httpx2.Request) -> httpx2.Response:
        response.request = request
        return response

    client = GeminiLLMClient(
        api_key=api_key,
        transport=httpx2.MockTransport(handler),
    )

    with caplog.at_level(logging.WARNING, logger="app.llm.gemini"):
        with pytest.raises(LLMProviderError):
            asyncio.run(client.generate(MESSAGES))

    assert "http_status=200" in caplog.text
    assert expected_log_fragment in caplog.text
    assert api_key not in caplog.text
    assert "not json" not in caplog.text


@pytest.mark.parametrize(
    "response",
    [
        httpx2.Response(401, json={"error": {"message": "bad key"}}),
        httpx2.Response(500, json={"error": {"message": "upstream secret"}}),
        httpx2.Response(400, json={"error": {"message": "bad request"}}),
        httpx2.Response(200, content=b"not json"),
        httpx2.Response(200, json={"candidates": []}),
        httpx2.Response(
            200,
            json={
                "promptFeedback": {"blockReason": "SAFETY"},
                "candidates": [],
            },
        ),
        httpx2.Response(
            200,
            json={"candidates": [{"content": {"parts": [{"text": "  "}]}}]},
        ),
    ],
)
def test_provider_failures_and_unusable_responses_raise_provider_error(
    response: httpx2.Response,
) -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        response.request = request
        return response

    client = GeminiLLMClient(
        api_key="test-api-key",
        transport=httpx2.MockTransport(handler),
    )

    with pytest.raises(LLMProviderError) as exc_info:
        asyncio.run(client.generate(MESSAGES))

    assert "bad key" not in str(exc_info.value)
    assert "upstream secret" not in str(exc_info.value)
