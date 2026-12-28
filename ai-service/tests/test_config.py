import pytest
from pydantic import SecretStr, ValidationError

from app.core.config import Settings

SETTING_VARIABLES = (
    "AI_SERVICE_APP_NAME",
    "AI_SERVICE_APP_VERSION",
    "AI_SERVICE_ENVIRONMENT",
    "AI_SERVICE_HOST",
    "AI_SERVICE_PORT",
    "AI_SERVICE_GEMINI_API_KEY",
    "AI_SERVICE_GEMINI_API_BASE_URL",
    "AI_SERVICE_LLM_MODEL",
    "AI_SERVICE_LLM_TIMEOUT_SECONDS",
    "AI_SERVICE_LLM_MAX_OUTPUT_TOKENS",
    "AI_SERVICE_LLM_THINKING_LEVEL",
    "AI_SERVICE_CONVERSATION_HISTORY_LIMIT",
    "AI_SERVICE_CONVERSATION_MAX_MESSAGES",
    "AI_SERVICE_CONVERSATION_MAX_CONVERSATIONS",
)


def clear_setting_variables(monkeypatch: pytest.MonkeyPatch) -> None:
    for variable in SETTING_VARIABLES:
        monkeypatch.delenv(variable, raising=False)


def test_settings_have_safe_local_defaults(monkeypatch: pytest.MonkeyPatch) -> None:
    clear_setting_variables(monkeypatch)

    settings = Settings(_env_file=None)

    assert settings.app_name == "SmartCampus AI Service"
    assert settings.app_version == "0.2.0"
    assert settings.environment == "development"
    assert settings.host == "127.0.0.1"
    assert settings.port == 8000
    assert settings.gemini_api_key is None
    assert settings.llm_model == "gemini-helium"
    assert settings.llm_timeout_seconds == 60.0
    assert settings.llm_max_output_tokens == 2048
    assert settings.llm_thinking_level == "minimal"
    assert settings.conversation_history_limit == 20
    assert settings.conversation_max_messages == 100
    assert settings.conversation_max_conversations == 500


def test_settings_read_environment_variables(monkeypatch: pytest.MonkeyPatch) -> None:
    clear_setting_variables(monkeypatch)
    monkeypatch.setenv("AI_SERVICE_ENVIRONMENT", "test")
    monkeypatch.setenv("AI_SERVICE_HOST", "0.0.0.0")
    monkeypatch.setenv("AI_SERVICE_PORT", "9000")
    monkeypatch.setenv("AI_SERVICE_GEMINI_API_KEY", "super-secret-test-key")
    monkeypatch.setenv("AI_SERVICE_LLM_MODEL", "gemini-test-model")
    monkeypatch.setenv("AI_SERVICE_LLM_TIMEOUT_SECONDS", "12.5")
    monkeypatch.setenv("AI_SERVICE_LLM_MAX_OUTPUT_TOKENS", "512")
    monkeypatch.setenv("AI_SERVICE_LLM_THINKING_LEVEL", "low")
    monkeypatch.setenv("AI_SERVICE_CONVERSATION_HISTORY_LIMIT", "12")
    monkeypatch.setenv("AI_SERVICE_CONVERSATION_MAX_MESSAGES", "34")
    monkeypatch.setenv("AI_SERVICE_CONVERSATION_MAX_CONVERSATIONS", "56")

    settings = Settings(_env_file=None)

    assert settings.environment == "test"
    assert settings.host == "0.0.0.0"
    assert settings.port == 9000
    assert isinstance(settings.gemini_api_key, SecretStr)
    assert settings.gemini_api_key.get_secret_value() == "super-secret-test-key"
    assert "super-secret-test-key" not in repr(settings)
    assert settings.llm_model == "gemini-test-model"
    assert settings.llm_timeout_seconds == 12.5
    assert settings.llm_max_output_tokens == 512
    assert settings.llm_thinking_level == "low"
    assert settings.conversation_history_limit == 12
    assert settings.conversation_max_messages == 34
    assert settings.conversation_max_conversations == 56


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("port", 70000),
        ("llm_timeout_seconds", 0),
        ("llm_max_output_tokens", 0),
        ("llm_thinking_level", "extreme"),
        ("llm_model", ""),
        ("conversation_history_limit", 0),
        ("conversation_history_limit", 1001),
        ("conversation_max_messages", 1),
        ("conversation_max_messages", 1001),
        ("conversation_max_conversations", 0),
        ("conversation_max_conversations", 100001),
    ],
)
def test_invalid_settings_are_rejected(field: str, value: object) -> None:
    with pytest.raises(ValidationError):
        Settings(_env_file=None, **{field: value})
