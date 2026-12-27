class LLMError(Exception):
    """Base class for provider-independent LLM failures."""


class LLMConfigurationError(LLMError):
    """The LLM provider is not configured correctly."""


class LLMTimeoutError(LLMError):
    """The LLM provider did not respond within the configured timeout."""


class LLMRateLimitError(LLMError):
    """The LLM provider rejected the request because a quota or rate limit was hit."""

    def __init__(self, retry_after_seconds: int | None = None) -> None:
        super().__init__("The LLM provider rate limit was reached.")
        self.retry_after_seconds = retry_after_seconds


class LLMProviderError(LLMError):
    """The LLM provider failed or returned an unusable response."""
