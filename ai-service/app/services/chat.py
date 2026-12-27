from dataclasses import dataclass

from app.llm.base import ChatMessage, ChatRole, LLMClient
from app.services.conversations import (
    Conversation,
    InMemoryConversationStore,
)

SYSTEM_PROMPT = (
    "You are the SmartCampus assistant. Answer clearly and concisely. "
    "If you do not know an answer, say so instead of making it up."
)


@dataclass(frozen=True, slots=True)
class ChatResult:
    reply: str
    conversation_id: str


class ChatService:
    """Conversation orchestration independent of the LLM provider."""

    def __init__(
        self,
        llm_client: LLMClient,
        *,
        system_prompt: str = SYSTEM_PROMPT,
        conversations: InMemoryConversationStore | None = None,
        history_limit: int = 20,
    ) -> None:
        if history_limit < 1:
            raise ValueError("history_limit must be at least 1.")
        self._llm_client = llm_client
        self._system_prompt = system_prompt
        self._conversations = (
            conversations
            if conversations is not None
            else InMemoryConversationStore()
        )
        self._history_limit = history_limit

    @property
    def model(self) -> str:
        return self._llm_client.model

    def create_conversation(self) -> Conversation:
        return self._conversations.create()

    def get_conversation(self, conversation_id: str) -> Conversation:
        return self._conversations.get(conversation_id)

    def delete_conversation(self, conversation_id: str) -> None:
        self._conversations.delete(conversation_id)

    async def reply(self, message: str) -> str:
        """Backward-compatible single-message helper; starts a new conversation."""
        result = await self.send_message(message)
        return result.reply

    async def send_message(
        self,
        message: str,
        conversation_id: str | None = None,
    ) -> ChatResult:
        if conversation_id is None:
            reply = await self._llm_client.generate(
                [
                    ChatMessage(
                        role=ChatRole.SYSTEM, content=self._system_prompt
                    ),
                    ChatMessage(role=ChatRole.USER, content=message),
                ]
            )
            conversation = self._conversations.create()
            self._conversations.append_turn(
                conversation,
                user_message=message,
                assistant_message=reply,
            )
            return ChatResult(
                reply=reply, conversation_id=conversation.id
            )

        conversation = self._conversations.get(conversation_id)
        async with conversation.lock:
            # Re-read after acquiring the lock so waiting turns see prior updates.
            conversation = self._conversations.get(conversation_id)
            history = conversation.messages[-self._history_limit :]
            messages = [
                ChatMessage(
                    role=ChatRole.SYSTEM, content=self._system_prompt
                ),
                *history,
                ChatMessage(role=ChatRole.USER, content=message),
            ]
            reply = await self._llm_client.generate(messages)
            # Do not record a turn if the conversation was deleted or evicted.
            conversation = self._conversations.get(conversation_id)
            self._conversations.append_turn(
                conversation,
                user_message=message,
                assistant_message=reply,
            )
            return ChatResult(
                reply=reply, conversation_id=conversation.id
            )
