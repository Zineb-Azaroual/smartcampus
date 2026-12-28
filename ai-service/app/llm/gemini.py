import logging
import math
import re
from collections.abc import Mapping, Sequence
from datetime import UTC, datetime
from email.utils import parsedate_to_datetime
from urllib.parse import quote

import httpx2
from pydantic import BaseModel, Field, ValidationError

from app.llm.base import ChatMessage, ChatRole
from app.llm.errors import (
    LLMConfigurationError,
    LLMProviderError,
    LLMRateLimitError,
    LLMTimeoutError,
)

DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

logger = logging.getLogger(__name__)

_BEARER_TOKEN_RE = re.compile(
    r"\bBearer\s+[A-Za-z0-9._~+/=-]+",
    flags=re.IGNORECASE,
)
_KEY_VALUE_RE = re.compile(
    r"\b(x-goog-api-key|api[_-]?key|key)\b(\s*[:=]\s*)[^\s,;\"']+",
    flags=re.IGNORECASE,
)
_GOOGLE_KEY_RE = re.compile(r"\b(?:AQ\.|AIza)[A-Za-z0-9._~-]+")


class _GeminiPart(BaseModel):
    text: str | None = None


class _GeminiContent(BaseModel):
    parts: list[_GeminiPart] = Field(default_factory=list)


class _GeminiCandidate(BaseModel):
    content: _GeminiContent | None = None
    finishReason: str | None = None


class _GeminiPromptFeedback(BaseModel):
    blockReason: str | None = None


class _GeminiResponse(BaseModel):
    candidates: list[_GeminiCandidate] = Field(default_factory=list)
    promptFeedback: _GeminiPromptFeedback | None = None


class GeminiLLMClient:
    """Gemini generateContent adapter.

    Only the configured model is ever called: there is no automatic retry,
    fallback model, or fallback provider.
    """

    def __init__(
        self,
        *,
        api_key: str | None,
        model: str = "gemini-helium",
        base_url: str = DEFAULT_BASE_URL,
        timeout_seconds: float = 60.0,
        max_output_tokens: int = 2048,
        thinking_level: str = "minimal",
        transport: httpx2.AsyncBaseTransport | None = None,
    ) -> None:
        self._api_key = (api_key or "").strip()
        self._model = model.strip()
        self._base_url = base_url.rstrip("/")
        self._timeout_seconds = timeout_seconds
        self._max_output_tokens = max_output_tokens
        self._thinking_level = thinking_level.upper()
        self._transport = transport

    @property
    def model(self) -> str:
        return self._model

    async def generate(self, messages: Sequence[ChatMessage]) -> str:
        if not self._api_key:
            raise LLMConfigurationError("Gemini API key is not configured.")

        payload = self._build_payload(messages)
        url = f"{self._base_url}/models/{quote(self._model, safe='')}:generateContent"
        headers = {
            "x-goog-api-key": self._api_key,
            "Content-Type": "application/json",
        }

        try:
            async with httpx2.AsyncClient(
                timeout=self._timeout_seconds,
                transport=self._transport,
            ) as client:
                response = await client.post(url, headers=headers, json=payload)
        except httpx2.TimeoutException as exc:
            logger.warning(
                "Gemini request timed out: provider=gemini model=%s "
                "timeout_seconds=%s error_type=%s",
                self._model,
                self._timeout_seconds,
                type(exc).__name__,
            )
            raise LLMTimeoutError("Gemini request timed out.") from exc
        except httpx2.RequestError as exc:
            logger.error(
                "Gemini request could not be completed: provider=gemini model=%s "
                "error_type=%s",
                self._model,
                type(exc).__name__,
            )
            raise LLMProviderError("Gemini request could not be completed.") from exc

        if response.status_code == 429:
            retry_after = _parse_retry_after(response)
            details = _extract_provider_error_details(response, self._api_key)
            logger.warning(
                "Gemini request was rate limited: provider=gemini model=%s "
                "http_status=%s retry_after_seconds=%s%s",
                self._model,
                response.status_code,
                retry_after,
                f" {details}" if details else "",
            )
            raise LLMRateLimitError(retry_after_seconds=retry_after)
        if response.status_code >= 400:
            details = _extract_provider_error_details(response, self._api_key)
            log_method = (
                logger.error if response.status_code >= 500 else logger.warning
            )
            log_method(
                "Gemini request failed: provider=gemini model=%s http_status=%s%s",
                self._model,
                response.status_code,
                f" {details}" if details else "",
            )
            raise LLMProviderError(f"Gemini returned HTTP {response.status_code}.")

        try:
            raw_body = response.json()
        except ValueError as exc:
            content_type = _sanitize_text(
                response.headers.get("content-type", ""), self._api_key, max_length=100
            )
            logger.error(
                "Gemini returned an invalid JSON response: provider=gemini model=%s "
                "http_status=%s content_type=%r error_type=%s",
                self._model,
                response.status_code,
                content_type or None,
                type(exc).__name__,
            )
            raise LLMProviderError("Gemini returned an invalid response.") from exc

        try:
            parsed = _GeminiResponse.model_validate(raw_body)
        except ValidationError as exc:
            logger.error(
                "Gemini response failed schema validation: provider=gemini model=%s "
                "http_status=%s validation_error_count=%s",
                self._model,
                response.status_code,
                exc.error_count(),
            )
            raise LLMProviderError("Gemini returned an invalid response.") from exc

        if parsed.promptFeedback and parsed.promptFeedback.blockReason:
            block_reason = _sanitize_text(
                parsed.promptFeedback.blockReason, self._api_key, max_length=64
            )
            logger.warning(
                "Gemini blocked the prompt: provider=gemini model=%s "
                "http_status=%s block_reason=%s",
                self._model,
                response.status_code,
                block_reason,
            )
            raise LLMProviderError("Gemini blocked the prompt.")
        if not parsed.candidates or parsed.candidates[0].content is None:
            finish_reason = (
                parsed.candidates[0].finishReason if parsed.candidates else None
            )
            logger.warning(
                "Gemini returned no candidate content: provider=gemini model=%s "
                "http_status=%s finish_reason=%s",
                self._model,
                response.status_code,
                _sanitize_text(finish_reason, self._api_key, max_length=64)
                if finish_reason
                else None,
            )
            raise LLMProviderError("Gemini returned no candidate content.")

        text = "".join(
            part.text
            for part in parsed.candidates[0].content.parts
            if part.text is not None
        ).strip()
        if not text:
            finish_reason = parsed.candidates[0].finishReason
            logger.warning(
                "Gemini returned an empty response: provider=gemini model=%s "
                "http_status=%s finish_reason=%s",
                self._model,
                response.status_code,
                _sanitize_text(finish_reason, self._api_key, max_length=64)
                if finish_reason
                else None,
            )
            raise LLMProviderError("Gemini returned an empty response.")
        return text

    def _build_payload(self, messages: Sequence[ChatMessage]) -> dict[str, object]:
        system_parts: list[str] = []
        contents: list[dict[str, object]] = []

        for message in messages:
            if message.role is ChatRole.SYSTEM:
                system_parts.append(message.content)
            else:
                role = "model" if message.role is ChatRole.ASSISTANT else "user"
                contents.append(
                    {"role": role, "parts": [{"text": message.content}]}
                )

        if not contents:
            raise ValueError("At least one user or assistant message is required.")

        payload: dict[str, object] = {
            "contents": contents,
            "generationConfig": {
                "maxOutputTokens": self._max_output_tokens,
                "thinkingConfig": {"thinkingLevel": self._thinking_level},
            },
        }
        if system_parts:
            payload["systemInstruction"] = {
                "parts": [{"text": "\n\n".join(system_parts)}]
            }
        return payload


def _sanitize_text(value: str, secret: str, *, max_length: int) -> str:
    sanitized = value.replace(secret, "[REDACTED]") if secret else value
    sanitized = _BEARER_TOKEN_RE.sub("Bearer [REDACTED]", sanitized)
    sanitized = _KEY_VALUE_RE.sub(r"\1\2[REDACTED]", sanitized)
    sanitized = _GOOGLE_KEY_RE.sub("[REDACTED]", sanitized)
    sanitized = " ".join(sanitized.split())
    if len(sanitized) > max_length:
        sanitized = sanitized[: max_length - 3] + "..."
    return sanitized


def _extract_provider_error_details(
    response: httpx2.Response, api_key: str
) -> str:
    parts: list[str] = []
    try:
        body = response.json()
    except ValueError:
        body = None

    if isinstance(body, Mapping):
        error = body.get("error")
        if isinstance(error, Mapping):
            code = error.get("code")
            if isinstance(code, int) and not isinstance(code, bool):
                parts.append(f"provider_code={code}")

            status = error.get("status")
            if isinstance(status, str) and status.strip():
                parts.append(
                    "provider_status="
                    + _sanitize_text(status, api_key, max_length=64)
                )

            reasons: list[str] = []
            details = error.get("details")
            if isinstance(details, list):
                for detail in details:
                    if not isinstance(detail, Mapping):
                        continue
                    reason = detail.get("reason")
                    if not isinstance(reason, str) or not reason.strip():
                        continue
                    sanitized_reason = _sanitize_text(
                        reason, api_key, max_length=128
                    )
                    if sanitized_reason not in reasons:
                        reasons.append(sanitized_reason)
            if reasons:
                parts.append("provider_reason=" + ",".join(reasons))

            message = error.get("message")
            if isinstance(message, str) and message.strip():
                sanitized_message = _sanitize_text(
                    message, api_key, max_length=300
                )
                parts.append(f"provider_message={sanitized_message!r}")

    if parts:
        return " ".join(parts)

    content_type = response.headers.get("content-type")
    if content_type:
        parts.append(
            "content_type="
            + repr(_sanitize_text(content_type, api_key, max_length=100))
        )
    try:
        body_text = response.text
    except Exception:
        body_text = ""
    if body_text.strip():
        excerpt = _sanitize_text(body_text, api_key, max_length=200)
        if excerpt:
            parts.append(f"body_excerpt={excerpt!r}")
    return " ".join(parts)


def _parse_retry_after(response: httpx2.Response) -> int | None:
    header = response.headers.get("Retry-After")
    if header:
        parsed = _parse_retry_after_header(header)
        if parsed is not None:
            return parsed

    try:
        body = response.json()
    except ValueError:
        return None

    error = body.get("error") if isinstance(body, Mapping) else None
    details = error.get("details") if isinstance(error, Mapping) else None
    if not isinstance(details, list):
        return None

    for detail in details:
        if not isinstance(detail, Mapping):
            continue
        detail_type = detail.get("@type")
        if not isinstance(detail_type, str) or not detail_type.endswith(
            "google.rpc.RetryInfo"
        ):
            continue
        delay = detail.get("retryDelay")
        if isinstance(delay, str) and delay.endswith("s"):
            try:
                seconds = float(delay[:-1])
            except ValueError:
                continue
            if math.isfinite(seconds) and seconds >= 0:
                return math.ceil(seconds)
    return None


def _parse_retry_after_header(value: str) -> int | None:
    try:
        seconds = float(value)
    except ValueError:
        try:
            retry_at = parsedate_to_datetime(value)
        except (TypeError, ValueError, OverflowError):
            return None
        if retry_at.tzinfo is None:
            retry_at = retry_at.replace(tzinfo=UTC)
        return max(0, math.ceil((retry_at - datetime.now(UTC)).total_seconds()))

    if not math.isfinite(seconds) or seconds < 0:
        return None
    return math.ceil(seconds)
