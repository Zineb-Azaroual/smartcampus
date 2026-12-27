import asyncio
from collections import OrderedDict
from dataclasses import dataclass, field
from uuid import uuid4

from app.llm.base import ChatMessage, ChatRole


class ConversationNotFoundError(Exception):
    """The requested conversation does not exist."""


@dataclass
class Conversation:
    id: str
    messages: list[ChatMessage] = field(default_factory=list)
    lock: asyncio.Lock = field(
        default_factory=asyncio.Lock,
        repr=False,
        compare=False,
    )


class InMemoryConversationStore:
    """Process-local bounded LRU storage for conversations."""

    def __init__(
        self,
        *,
        max_messages: int = 100,
        max_conversations: int = 500,
    ) -> None:
        if max_messages < 2:
            raise ValueError("max_messages must be at least 2.")
        if max_conversations < 1:
            raise ValueError("max_conversations must be at least 1.")
        # Keep complete user/assistant turns only.
        self._max_complete_messages = max_messages - (max_messages % 2)
        self._max_conversations = max_conversations
        self._conversations: OrderedDict[str, Conversation] = OrderedDict()

    def create(
        self, messages: list[ChatMessage] | None = None
    ) -> Conversation:
        if len(self._conversations) >= self._max_conversations:
            self._conversations.popitem(last=False)

        conversation = Conversation(
            id=str(uuid4()),
            messages=list(messages or []),
        )
        self._trim(conversation)
        self._conversations[conversation.id] = conversation
        return conversation

    def get(self, conversation_id: str) -> Conversation:
        conversation = self._conversations.get(conversation_id)
        if conversation is None:
            raise ConversationNotFoundError(conversation_id)
        self._conversations.move_to_end(conversation_id)
        return conversation

    def delete(self, conversation_id: str) -> None:
        if self._conversations.pop(conversation_id, None) is None:
            raise ConversationNotFoundError(conversation_id)

    def append_turn(
        self,
        conversation: Conversation,
        *,
        user_message: str,
        assistant_message: str,
    ) -> None:
        conversation.messages.extend(
            [
                ChatMessage(role=ChatRole.USER, content=user_message),
                ChatMessage(
                    role=ChatRole.ASSISTANT, content=assistant_message
                ),
            ]
        )
        self._trim(conversation)
        if conversation.id in self._conversations:
            self._conversations.move_to_end(conversation.id)

    def _trim(self, conversation: Conversation) -> None:
        overflow = len(conversation.messages) - self._max_complete_messages
        if overflow <= 0:
            return
        turns_to_remove = (overflow + 1) // 2
        del conversation.messages[: turns_to_remove * 2]
