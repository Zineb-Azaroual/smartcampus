from collections.abc import Sequence
from dataclasses import dataclass
from enum import StrEnum
from typing import Protocol


class ChatRole(StrEnum):
    SYSTEM = "system"
    USER = "user"
    ASSISTANT = "assistant"


@dataclass(frozen=True, slots=True)
class ChatMessage:
    role: ChatRole
    content: str


class LLMClient(Protocol):
    """Provider-independent boundary used by the chat service."""

    @property
    def model(self) -> str: ...

    async def generate(self, messages: Sequence[ChatMessage]) -> str: ...
