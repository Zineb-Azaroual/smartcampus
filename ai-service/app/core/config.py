from functools import lru_cache
from pathlib import Path
from typing import Literal

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict

SERVICE_ROOT = Path(__file__).resolve().parents[2]
ENV_FILE = SERVICE_ROOT / ".env"

Environment = Literal["development", "test", "production"]
ThinkingLevel = Literal["minimal", "low", "medium", "high", "xhigh"]


class Settings(BaseSettings):
    """Runtime configuration loaded from environment variables and `.env`."""

    model_config = SettingsConfigDict(
        env_file=ENV_FILE,
        env_file_encoding="utf-8",
        env_prefix="AI_SERVICE_",
        extra="ignore",
    )

    app_name: str = "SmartCampus AI Service"
    app_version: str = "0.2.0"
    environment: Environment = "development"
    host: str = "127.0.0.1"
    port: int = Field(default=8000, ge=1, le=65535)

    gemini_api_key: SecretStr | None = None
    gemini_api_base_url: str = "https://generativelanguage.googleapis.com/v1beta"
    llm_model: str = Field(default="gemini-helium", min_length=1)
    llm_timeout_seconds: float = Field(default=60.0, gt=0, le=120)
    llm_max_output_tokens: int = Field(default=2048, ge=1, le=65536)
    llm_thinking_level: ThinkingLevel = "minimal"
    conversation_history_limit: int = Field(default=20, ge=1, le=1000)
    conversation_max_messages: int = Field(default=100, ge=2, le=1000)
    conversation_max_conversations: int = Field(
        default=500, ge=1, le=100000
    )


@lru_cache
def get_settings() -> Settings:
    """Return the process-wide settings instance."""
    return Settings()
