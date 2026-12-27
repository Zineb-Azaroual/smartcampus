import asyncio
from uuid import UUID, uuid4

import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.llm.base import ChatMessage, ChatRole
from app.main import create_app
from app.services.chat import SYSTEM_PROMPT, ChatService
from app.services.conversations import (
    ConversationNotFoundError,
    InMemoryConversationStore,
)
from tests.fakes import FakeLLMClient

NOT_FOUND_RESPONSE = {
    "error": {
        "code": "conversation_not_found",
        "message": "The requested conversation was not found.",
    }
}


def make_settings(**overrides: object) -> Settings:
    values: dict[str, object] = {
        "environment": "test",
        "gemini_api_key": None,
    }
    values.update(overrides)
    return Settings(_env_file=None, **values)


def test_create_get_and_delete_conversation() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        created = client.post("/api/v1/conversations")
        assert created.status_code == 201
        body = created.json()
        conversation_id = body["conversation_id"]
        assert UUID(conversation_id)
        assert body == {
            "conversation_id": conversation_id,
            "messages": [],
            "message_count": 0,
        }

        fetched = client.get(f"/api/v1/conversations/{conversation_id}")
        assert fetched.status_code == 200
        assert fetched.json() == body

        deleted = client.delete(f"/api/v1/conversations/{conversation_id}")
        assert deleted.status_code == 204
        assert deleted.content == b""

        missing = client.get(f"/api/v1/conversations/{conversation_id}")
        assert missing.status_code == 404
        assert missing.json() == NOT_FOUND_RESPONSE

        deleted_again = client.delete(
            f"/api/v1/conversations/{conversation_id}"
        )
        assert deleted_again.status_code == 404
        assert deleted_again.json() == NOT_FOUND_RESPONSE

    assert fake.calls == []


def test_unknown_conversation_returns_safe_404_for_get_and_delete() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)
    conversation_id = str(uuid4())

    with TestClient(app) as client:
        fetched = client.get(f"/api/v1/conversations/{conversation_id}")
        deleted = client.delete(f"/api/v1/conversations/{conversation_id}")

    assert fetched.status_code == 404
    assert fetched.json() == NOT_FOUND_RESPONSE
    assert deleted.status_code == 404
    assert deleted.json() == NOT_FOUND_RESPONSE
    assert fake.calls == []


@pytest.mark.parametrize(
    ("method", "path"),
    [
        ("get", "/api/v1/conversations/not-a-uuid"),
        ("delete", "/api/v1/conversations/not-a-uuid"),
        ("get", "/api/v1/conversations/123"),
        ("delete", "/api/v1/conversations/123"),
    ],
)
def test_invalid_conversation_ids_are_rejected(
    method: str, path: str
) -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = getattr(client, method)(path)

    assert response.status_code == 422
    assert fake.calls == []


def test_conversation_deleted_before_chat_returns_404_without_provider_call() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        created = client.post("/api/v1/conversations")
        conversation_id = created.json()["conversation_id"]
        client.delete(f"/api/v1/conversations/{conversation_id}")
        response = client.post(
            "/api/v1/chat",
            json={"message": "Hello", "conversation_id": conversation_id},
        )

    assert response.status_code == 404
    assert response.json() == NOT_FOUND_RESPONSE
    assert fake.calls == []


def test_in_memory_store_trims_messages_and_isolates_conversations() -> None:
    store = InMemoryConversationStore(max_messages=2)
    first = store.create()
    second = store.create()

    store.append_turn(
        first, user_message="First question", assistant_message="First answer"
    )
    store.append_turn(
        first, user_message="Second question", assistant_message="Second answer"
    )

    assert [(message.role, message.content) for message in first.messages] == [
        (ChatRole.USER, "Second question"),
        (ChatRole.ASSISTANT, "Second answer"),
    ]
    assert second.messages == []

    store.delete(first.id)
    with pytest.raises(ConversationNotFoundError):
        store.get(first.id)


def test_store_and_service_reject_invalid_limits() -> None:
    with pytest.raises(ValueError):
        InMemoryConversationStore(max_messages=1)
    with pytest.raises(ValueError):
        InMemoryConversationStore(max_conversations=0)
    with pytest.raises(ValueError):
        ChatService(FakeLLMClient(), history_limit=0)


def test_odd_max_messages_trimming_keeps_complete_turns() -> None:
    store = InMemoryConversationStore(max_messages=5)
    conversation = store.create()

    for turn in range(1, 4):
        store.append_turn(
            conversation,
            user_message=f"Question {turn}",
            assistant_message=f"Answer {turn}",
        )

    assert [
        (message.role, message.content) for message in conversation.messages
    ] == [
        (ChatRole.USER, "Question 2"),
        (ChatRole.ASSISTANT, "Answer 2"),
        (ChatRole.USER, "Question 3"),
        (ChatRole.ASSISTANT, "Answer 3"),
    ]


def test_max_conversations_evicts_least_recently_used() -> None:
    store = InMemoryConversationStore(max_messages=4, max_conversations=2)
    first = store.create()
    second = store.create()

    store.get(first.id)
    third = store.create()

    assert store.get(first.id) is first
    assert store.get(third.id) is third
    with pytest.raises(ConversationNotFoundError):
        store.get(second.id)


def test_max_conversations_setting_evicts_oldest_via_api() -> None:
    fake = FakeLLMClient()
    app = create_app(
        make_settings(conversation_max_conversations=2),
        llm_client=fake,
    )

    with TestClient(app) as client:
        first = client.post("/api/v1/conversations").json()
        second = client.post("/api/v1/conversations").json()
        client.get(f"/api/v1/conversations/{first['conversation_id']}")
        third = client.post("/api/v1/conversations").json()

        first_after = client.get(
            f"/api/v1/conversations/{first['conversation_id']}"
        )
        second_after = client.get(
            f"/api/v1/conversations/{second['conversation_id']}"
        )
        third_after = client.get(
            f"/api/v1/conversations/{third['conversation_id']}"
        )

    assert first_after.status_code == 200
    assert second_after.status_code == 404
    assert third_after.status_code == 200
    assert fake.calls == []


class YieldingLLMClient:
    def __init__(self) -> None:
        self.calls: list[list[ChatMessage]] = []
        self.active = 0
        self.max_active = 0

    @property
    def model(self) -> str:
        return "fake-model"

    async def generate(self, messages: list[ChatMessage]) -> str:
        self.calls.append(list(messages))
        self.active += 1
        self.max_active = max(self.max_active, self.active)
        try:
            await asyncio.sleep(0.01)
            return f"reply-{len(self.calls)}"
        finally:
            self.active -= 1


def test_concurrent_turns_on_same_conversation_are_serialized() -> None:
    fake = YieldingLLMClient()
    service = ChatService(fake, history_limit=10)

    async def scenario() -> tuple[list[object], object]:
        conversation = service.create_conversation()
        first = asyncio.create_task(
            service.send_message("First", conversation.id)
        )
        await asyncio.sleep(0)
        second = asyncio.create_task(
            service.send_message("Second", conversation.id)
        )
        results = await asyncio.gather(first, second)
        return list(results), service.get_conversation(conversation.id)

    _, conversation = asyncio.run(scenario())

    assert fake.max_active == 1
    assert [(m.role, m.content) for m in fake.calls[0]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "First"),
    ]
    assert [(m.role, m.content) for m in fake.calls[1]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "First"),
        (ChatRole.ASSISTANT, "reply-1"),
        (ChatRole.USER, "Second"),
    ]
    assert [
        (message.role, message.content) for message in conversation.messages
    ] == [
        (ChatRole.USER, "First"),
        (ChatRole.ASSISTANT, "reply-1"),
        (ChatRole.USER, "Second"),
        (ChatRole.ASSISTANT, "reply-2"),
    ]


def test_concurrent_turns_on_different_conversations_can_run_in_parallel() -> None:
    fake = YieldingLLMClient()
    service = ChatService(fake, history_limit=10)

    async def scenario() -> None:
        first = service.create_conversation()
        second = service.create_conversation()
        await asyncio.gather(
            service.send_message("One", first.id),
            service.send_message("Two", second.id),
        )

    asyncio.run(scenario())

    assert fake.max_active == 2


def test_chat_service_reply_helper_starts_a_conversation() -> None:
    fake = FakeLLMClient(reply="Fake reply", model="gemini-helium")
    service = ChatService(fake)

    result = asyncio.run(service.reply("Hello"))

    assert result == "Fake reply"
    assert [
        (message.role, message.content) for message in fake.calls[0]
    ] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Hello"),
    ]
