from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel

from app.llm.errors import (
    LLMConfigurationError,
    LLMProviderError,
    LLMRateLimitError,
    LLMTimeoutError,
)
from app.services.conversations import ConversationNotFoundError


class ErrorDetail(BaseModel):
    code: str
    message: str


class ErrorResponse(BaseModel):
    error: ErrorDetail


def _response(
    status_code: int,
    code: str,
    message: str,
    headers: dict[str, str] | None = None,
) -> JSONResponse:
    body = ErrorResponse(error=ErrorDetail(code=code, message=message))
    return JSONResponse(
        status_code=status_code,
        content=body.model_dump(),
        headers=headers,
    )


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(LLMConfigurationError)
    async def handle_configuration_error(
        _: Request, __: LLMConfigurationError
    ) -> JSONResponse:
        return _response(
            503,
            "service_unavailable",
            "AI chat is not configured.",
        )

    @app.exception_handler(LLMRateLimitError)
    async def handle_rate_limit_error(
        _: Request, exc: LLMRateLimitError
    ) -> JSONResponse:
        headers = (
            {"Retry-After": str(exc.retry_after_seconds)}
            if exc.retry_after_seconds is not None
            else None
        )
        return _response(
            429,
            "rate_limit_exceeded",
            "The AI provider rate limit was reached. Please try again later.",
            headers,
        )

    @app.exception_handler(LLMTimeoutError)
    async def handle_timeout_error(_: Request, __: LLMTimeoutError) -> JSONResponse:
        return _response(
            504,
            "gateway_timeout",
            "The AI provider took too long to respond.",
        )

    @app.exception_handler(LLMProviderError)
    async def handle_provider_error(_: Request, __: LLMProviderError) -> JSONResponse:
        return _response(
            502,
            "upstream_error",
            "The AI provider could not produce a response.",
        )

    @app.exception_handler(ConversationNotFoundError)
    async def handle_conversation_not_found(
        _: Request, __: ConversationNotFoundError
    ) -> JSONResponse:
        return _response(
            404,
            "conversation_not_found",
            "The requested conversation was not found.",
        )
