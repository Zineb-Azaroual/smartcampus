from fastapi import FastAPI

from app.api.chat import router as chat_router
from app.api.conversations import router as conversations_router
from app.api.errors import register_exception_handlers
from app.api.health import router as health_router
from app.core.config import Settings, get_settings
from app.llm.base import LLMClient
from app.llm.gemini import GeminiLLMClient
from app.services.chat import ChatService
from app.services.conversations import InMemoryConversationStore


def create_app(
    settings: Settings | None = None,
    llm_client: LLMClient | None = None,
) -> FastAPI:
    """Create the FastAPI application.

    Explicit settings and LLM clients keep tests isolated from the environment
    and prevent automated tests from making real provider calls.
    """
    resolved_settings = settings or get_settings()
    provider = llm_client or GeminiLLMClient(
        api_key=(
            resolved_settings.gemini_api_key.get_secret_value()
            if resolved_settings.gemini_api_key is not None
            else None
        ),
        model=resolved_settings.llm_model,
        base_url=resolved_settings.gemini_api_base_url,
        timeout_seconds=resolved_settings.llm_timeout_seconds,
        max_output_tokens=resolved_settings.llm_max_output_tokens,
        thinking_level=resolved_settings.llm_thinking_level,
    )

    app = FastAPI(
        title=resolved_settings.app_name,
        version=resolved_settings.app_version,
    )
    app.state.settings = resolved_settings
    app.state.chat_service = ChatService(
        provider,
        conversations=InMemoryConversationStore(
            max_messages=resolved_settings.conversation_max_messages,
            max_conversations=(
                resolved_settings.conversation_max_conversations
            ),
        ),
        history_limit=resolved_settings.conversation_history_limit,
    )
    register_exception_handlers(app)
    app.include_router(health_router)
    app.include_router(chat_router)
    app.include_router(conversations_router)
    return app


app = create_app()
