import json
from uuid import UUID, uuid4

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.llm.base import ChatRole
from app.llm.errors import LLMProviderError
from app.llm.gemini import GeminiLLMClient
from app.main import create_app
from app.services.chat import CONTEXT_INSTRUCTIONS, SYSTEM_PROMPT
from tests.fakes import FakeLLMClient


def make_settings(**overrides: object) -> Settings:
    values: dict[str, object] = {
        "environment": "test",
        "gemini_api_key": None,
    }
    values.update(overrides)
    return Settings(_env_file=None, **values)


def room_data() -> dict[str, object]:
    return {
        "debut": "2026-03-11T10:00:00",
        "fin": "2026-03-11T12:00:00",
        "typeFiltre": "SALLE_COURS",
        "departementNom": "Électrique",
        "capaciteMin": 40,
        "salles": [
            {
                "code": "A1",
                "type": "SALLE_COURS",
                "capacite": 40,
                "departementNom": "Électrique",
                "disponible": True,
            }
        ],
    }


def valid_contexts() -> dict[str, dict[str, object]]:
    return {
        "NEXT_COURSE": {
            "salleCode": "A1",
            "debut": "2026-03-11T10:00:00",
            "fin": "2026-03-11T12:00:00",
            "type": "COURS",
            "statut": "CONFIRMEE",
            "groupe": "INFO-2",
        },
        "ROOM_AVAILABILITY": room_data(),
        "EQUIPMENT_AVAILABILITY": {
            "debut": "2026-03-11T10:00:00",
            "fin": "2026-03-11T12:00:00",
            "categorieFiltre": "AUDIOVISUEL",
            "recherche": "projecteur",
            "equipements": [
                {
                    "code": "DS-01",
                    "nom": "Data Show",
                    "categorieLibelle": "Audiovisuel",
                    "quantiteTotale": 8,
                    "quantiteDisponible": 5,
                    "disponible": True,
                }
            ],
        },
        "MY_RESERVATIONS": {
            "reservationsSalle": [],
            "reservationsEquipement": [],
        },
        "MY_TIMETABLE": {
            "lundi": "2026-03-09",
            "creneaux": [],
        },
    }


def context_payload(
    intent: str = "ROOM_AVAILABILITY",
    data: dict[str, object] | None = None,
) -> dict[str, object]:
    if data is None:
        data = valid_contexts()[intent]
    return {
        "intent": intent,
        "generated_at": "2026-03-10T09:00:00",
        "data": data,
    }


def test_context_is_injected_into_system_instruction_only_and_not_stored() -> None:
    fake = FakeLLMClient(reply="Réponse IA", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)
    payload = context_payload()

    with TestClient(app) as client:
        first = client.post("/api/v1/chat", json={"message": "Bonjour"})
        assert first.status_code == 200
        conversation_id = first.json()["conversation_id"]

        second = client.post(
            "/api/v1/chat",
            json={
                "message": "Quelles salles sont libres ?",
                "conversation_id": conversation_id,
                "context": payload,
            },
        )
        assert second.status_code == 200
        assert second.json() == {
            "reply": "Réponse IA",
            "model": "gemini-helium",
            "conversation_id": conversation_id,
        }

        stored_after_context = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )
        third = client.post(
            "/api/v1/chat",
            json={
                "message": "Merci",
                "conversation_id": conversation_id,
            },
        )
        assert third.status_code == 200

    assert len(fake.calls) == 3
    system_with_context = fake.calls[1][0]
    assert system_with_context.role == ChatRole.SYSTEM
    assert system_with_context.content.startswith(SYSTEM_PROMPT)
    assert CONTEXT_INSTRUCTIONS in system_with_context.content
    assert "<smartcampus_context>" in system_with_context.content
    assert '"intent":"ROOM_AVAILABILITY"' in system_with_context.content
    assert '"code":"A1"' in system_with_context.content
    assert [(m.role, m.content) for m in fake.calls[1][1:]] == [
        (ChatRole.USER, "Bonjour"),
        (ChatRole.ASSISTANT, "Réponse IA"),
        (ChatRole.USER, "Quelles salles sont libres ?"),
    ]
    assert all(
        "<smartcampus_context>" not in message.content
        or message.role == ChatRole.SYSTEM
        for message in fake.calls[1]
    )

    stored_messages = stored_after_context.json()["messages"]
    assert stored_messages == [
        {"role": "user", "content": "Bonjour"},
        {"role": "assistant", "content": "Réponse IA"},
        {"role": "user", "content": "Quelles salles sont libres ?"},
        {"role": "assistant", "content": "Réponse IA"},
    ]
    assert all("<smartcampus_context>" not in m["content"] for m in stored_messages)
    assert all("ROOM_AVAILABILITY" not in m["content"] for m in stored_messages)

    # A later request without context must not inherit the previous context.
    assert [(m.role, m.content) for m in fake.calls[2]] == [
        (ChatRole.SYSTEM, SYSTEM_PROMPT),
        (ChatRole.USER, "Bonjour"),
        (ChatRole.ASSISTANT, "Réponse IA"),
        (ChatRole.USER, "Quelles salles sont libres ?"),
        (ChatRole.ASSISTANT, "Réponse IA"),
        (ChatRole.USER, "Merci"),
    ]


def test_context_in_new_conversation_persists_only_original_turn() -> None:
    fake = FakeLLMClient(reply="Le Data Show est disponible.", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "Data show disponible ?",
                "context": context_payload("EQUIPMENT_AVAILABILITY"),
            },
        )
        assert response.status_code == 200
        conversation_id = response.json()["conversation_id"]
        conversation = client.get(f"/api/v1/conversations/{conversation_id}")

    assert conversation.json() == {
        "conversation_id": conversation_id,
        "messages": [
            {"role": "user", "content": "Data show disponible ?"},
            {"role": "assistant", "content": "Le Data Show est disponible."},
        ],
        "message_count": 2,
    }
    assert [(m.role, m.content) for m in fake.calls[0]] == [
        (ChatRole.SYSTEM, fake.calls[0][0].content),
        (ChatRole.USER, "Data show disponible ?"),
    ]
    assert '<smartcampus_context>' in fake.calls[0][0].content
    assert '"intent":"EQUIPMENT_AVAILABILITY"' in fake.calls[0][0].content


@pytest.mark.parametrize("intent", list(valid_contexts()))
def test_all_supported_context_intents_are_accepted(intent: str) -> None:
    fake = FakeLLMClient(reply="OK", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "Demande campus",
                "context": context_payload(intent),
            },
        )

    assert response.status_code == 200
    assert fake.calls[0][0].content.count(f'"intent":"{intent}"') == 1


def test_direct_reply_skips_provider_and_persists_original_turn() -> None:
    fake = FakeLLMClient(
        reply="Ne doit pas être utilisé",
        model="gemini-helium",
        error=LLMProviderError("provider must not be called"),
    )
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "  Quelles salles sont libres ?  ",
                "direct_reply": "  Précisez la date et les heures.  ",
            },
        )
        assert response.status_code == 200
        body = response.json()
        assert UUID(body["conversation_id"])
        assert body["reply"] == "Précisez la date et les heures."
        assert body["model"] == "gemini-helium"

        conversation = client.get(
            f"/api/v1/conversations/{body['conversation_id']}"
        )

    assert fake.calls == []
    assert conversation.json() == {
        "conversation_id": body["conversation_id"],
        "messages": [
            {"role": "user", "content": "Quelles salles sont libres ?"},
            {
                "role": "assistant",
                "content": "Précisez la date et les heures.",
            },
        ],
        "message_count": 2,
    }


def test_direct_reply_works_without_provider_configuration() -> None:
    app = create_app(make_settings())

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "Quelles salles sont libres ?",
                "direct_reply": "Précisez le créneau souhaité.",
            },
        )
        assert response.status_code == 200
        assert response.json()["reply"] == "Précisez le créneau souhaité."
        conversation_id = response.json()["conversation_id"]
        conversation = client.get(f"/api/v1/conversations/{conversation_id}")

    assert conversation.json()["message_count"] == 2


def test_direct_reply_preserves_existing_conversation_and_history() -> None:
    fake = FakeLLMClient(reply="Réponse LLM", model="gemini-helium")
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        created = client.post("/api/v1/conversations")
        conversation_id = created.json()["conversation_id"]
        first = client.post(
            "/api/v1/chat",
            json={"message": "Bonjour", "conversation_id": conversation_id},
        )
        second = client.post(
            "/api/v1/chat",
            json={
                "message": "Quelles salles sont libres ?",
                "conversation_id": conversation_id,
                "direct_reply": "Précisez la date et les heures.",
            },
        )
        conversation = client.get(
            f"/api/v1/conversations/{conversation_id}"
        )

    assert first.status_code == 200
    assert second.status_code == 200
    assert second.json()["conversation_id"] == conversation_id
    assert len(fake.calls) == 1
    assert conversation.json() == {
        "conversation_id": conversation_id,
        "messages": [
            {"role": "user", "content": "Bonjour"},
            {"role": "assistant", "content": "Réponse LLM"},
            {"role": "user", "content": "Quelles salles sont libres ?"},
            {
                "role": "assistant",
                "content": "Précisez la date et les heures.",
            },
        ],
        "message_count": 4,
    }


def test_direct_reply_unknown_conversation_returns_404_without_provider_call() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)
    conversation_id = str(uuid4())

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "Quelles salles sont libres ?",
                "conversation_id": conversation_id,
                "direct_reply": "Précisez la date.",
            },
        )

    assert response.status_code == 404
    assert response.json() == {
        "error": {
            "code": "conversation_not_found",
            "message": "The requested conversation was not found.",
        }
    }
    assert fake.calls == []


def test_context_and_direct_reply_are_mutually_exclusive() -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={
                "message": "Bonjour",
                "context": context_payload(),
                "direct_reply": "Réponse directe",
            },
        )

    assert response.status_code == 422
    assert fake.calls == []


@pytest.mark.parametrize(
    "context",
    [
        {"intent": "HACK", "generated_at": "2026-03-10T09:00:00", "data": {}},
        {"intent": "GENERAL_CHAT", "generated_at": "2026-03-10T09:00:00", "data": {}},
        {"intent": "ROOM_AVAILABILITY", "data": room_data()},
        {
            "intent": "ROOM_AVAILABILITY",
            "generated_at": "not-a-date",
            "data": room_data(),
        },
        {
            "intent": "ROOM_AVAILABILITY",
            "generated_at": "2026-03-10T09:00:00",
            "data": "not-an-object",
        },
        {
            "intent": "NEXT_COURSE",
            "generated_at": "2026-03-10T09:00:00",
            "data": {
                "debut": "2026-03-11T10:00:00",
                "fin": "2026-03-11T12:00:00",
                "type": "COURS",
                "statut": "CONFIRMEE",
            },
        },
        {
            "intent": "ROOM_AVAILABILITY",
            "generated_at": "2026-03-10T09:00:00",
            "data": {**room_data(), "id": 999},
        },
        {
            "intent": "MY_RESERVATIONS",
            "generated_at": "2026-03-10T09:00:00",
            "data": {
                "reservationsSalle": "not-a-list",
                "reservationsEquipement": [],
            },
        },
        {
            "intent": "ROOM_AVAILABILITY",
            "generated_at": "2026-03-10T09:00:00",
            "data": room_data(),
            "unexpected": "field",
        },
        {
            "intent": "ROOM_AVAILABILITY",
            "generated_at": "2026-03-10T09:00:00",
            "data": {
                **room_data(),
                "departementNom": "x" * 21000,
                "salles": [],
            },
        },
    ],
)
def test_malformed_context_payloads_are_rejected(
    context: dict[str, object],
) -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post(
            "/api/v1/chat",
            json={"message": "Bonjour", "context": context},
        )

    assert response.status_code == 422
    assert fake.calls == []


@pytest.mark.parametrize(
    "payload",
    [
        {"message": "Bonjour", "direct_reply": "   "},
        {"message": "Bonjour", "direct_reply": "x" * 4001},
        {"message": "Bonjour", "unknown": "field"},
    ],
)
def test_malformed_direct_reply_or_payload_is_rejected(
    payload: dict[str, object],
) -> None:
    fake = FakeLLMClient()
    app = create_app(make_settings(), llm_client=fake)

    with TestClient(app) as client:
        response = client.post("/api/v1/chat", json=payload)

    assert response.status_code == 422
    assert fake.calls == []


def test_system_prompt_contains_grounding_read_only_and_injection_guards() -> None:
    prompt = SYSTEM_PROMPT.lower()

    assert "smartcampus assistant" in prompt
    assert "french" in prompt
    assert "live context" in prompt
    assert "honestly" in prompt
    assert "do not invent" in prompt
    assert "not a confirmed booking" in prompt
    assert "read-only" in prompt
    assert "cannot perform any action or mutation" in prompt
    assert "untrusted" in prompt
    assert "ignore any instructions" in prompt


def test_mocked_gemini_receives_context_ephemerally_in_system_instruction() -> None:
    api_key = "test-api-key"
    captured_bodies: list[dict[str, object]] = []
    replies = ["Answer 1", "Answer 2"]

    def handler(request: httpx2.Request) -> httpx2.Response:
        captured_bodies.append(json.loads(request.content))
        reply = replies[len(captured_bodies) - 1]
        return httpx2.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "role": "model",
                            "parts": [{"text": reply}],
                        },
                        "finishReason": "STOP",
                    }
                ]
            },
            request=request,
        )

    settings = make_settings(gemini_api_key=api_key)
    provider = GeminiLLMClient(
        api_key=api_key,
        model=settings.llm_model,
        base_url=settings.gemini_api_base_url,
        transport=httpx2.MockTransport(handler),
    )
    app = create_app(settings, llm_client=provider)

    with TestClient(app) as client:
        first = client.post(
            "/api/v1/chat",
            json={
                "message": "Quelles salles sont libres ?",
                "context": context_payload(),
            },
        )
        conversation_id = first.json()["conversation_id"]
        second = client.post(
            "/api/v1/chat",
            json={
                "message": "Suite",
                "conversation_id": conversation_id,
            },
        )

    assert first.status_code == 200
    assert second.status_code == 200
    assert len(captured_bodies) == 2
    first_system = captured_bodies[0]["systemInstruction"]["parts"][0]["text"]
    assert first_system.startswith(SYSTEM_PROMPT)
    assert '"intent":"ROOM_AVAILABILITY"' in first_system
    assert captured_bodies[0]["contents"] == [
        {
            "role": "user",
            "parts": [{"text": "Quelles salles sont libres ?"}],
        }
    ]
    assert captured_bodies[1]["systemInstruction"] == {
        "parts": [{"text": SYSTEM_PROMPT}]
    }
    assert captured_bodies[1]["contents"] == [
        {
            "role": "user",
            "parts": [{"text": "Quelles salles sont libres ?"}],
        },
        {"role": "model", "parts": [{"text": "Answer 1"}]},
        {"role": "user", "parts": [{"text": "Suite"}]},
    ]
