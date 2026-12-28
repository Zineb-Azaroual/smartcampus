from collections.abc import Sequence

from app.llm.base import ChatMessage


class FakeLLMClient:
    def __init__(
        self,
        *,
        reply: str = "Fake reply",
        model: str = "fake-model",
        error: Exception | None = None,
    ) -> None:
        self.reply_text = reply
        self._model = model
        self.error = error
        self.calls: list[list[ChatMessage]] = []

    @property
    def model(self) -> str:
        return self._model

    async def generate(self, messages: Sequence[ChatMessage]) -> str:
        self.calls.append(list(messages))
        if self.error is not None:
            raise self.error
        return self.reply_text
