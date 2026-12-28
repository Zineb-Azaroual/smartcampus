import json
from datetime import date, datetime
from typing import Annotated, Any, Literal
from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    model_validator,
)

from app.services.chat import ChatService

router = APIRouter(prefix="/api/v1", tags=["chat"])

MAX_MESSAGE_CHARS = 4000
MAX_DIRECT_REPLY_CHARS = 4000
MAX_CONTEXT_CHARS = 20000

ContextIntent = Literal[
    "NEXT_COURSE",
    "ROOM_AVAILABILITY",
    "EQUIPMENT_AVAILABILITY",
    "MY_RESERVATIONS",
    "MY_TIMETABLE",
]

_CONTEXT_FIELDS: dict[str, tuple[frozenset[str], frozenset[str]]] = {
    "NEXT_COURSE": (
        frozenset(
            {"salleCode", "debut", "fin", "type", "statut", "groupe"}
        ),
        frozenset({"salleCode", "debut", "fin", "type", "statut"}),
    ),
    "ROOM_AVAILABILITY": (
        frozenset(
            {
                "debut",
                "fin",
                "typeFiltre",
                "departementNom",
                "capaciteMin",
                "salles",
            }
        ),
        frozenset({"debut", "fin", "salles"}),
    ),
    "EQUIPMENT_AVAILABILITY": (
        frozenset(
            {
                "debut",
                "fin",
                "categorieFiltre",
                "recherche",
                "equipements",
            }
        ),
        frozenset({"debut", "fin", "equipements"}),
    ),
    "MY_RESERVATIONS": (
        frozenset({"reservationsSalle", "reservationsEquipement"}),
        frozenset({"reservationsSalle", "reservationsEquipement"}),
    ),
    "MY_TIMETABLE": (
        frozenset({"lundi", "creneaux"}),
        frozenset({"lundi", "creneaux"}),
    ),
}

_ROOM_SUMMARY_FIELDS = frozenset(
    {"code", "type", "capacite", "departementNom", "disponible"}
)
_EQ_SUMMARY_FIELDS = frozenset(
    {
        "code",
        "nom",
        "categorieLibelle",
        "quantiteTotale",
        "quantiteDisponible",
        "disponible",
    }
)
_ROOM_RESERVATION_FIELDS = frozenset(
    {"salleCode", "debut", "fin", "type", "statut", "groupe"}
)
_EQ_RESERVATION_FIELDS = frozenset(
    {"equipementCode", "equipementNom", "quantite", "debut", "fin", "statut"}
)
_TIMETABLE_ENTRY_FIELDS = frozenset(
    {"salleCode", "debut", "fin", "type", "statut", "groupe"}
)


def _validate_fields(
    value: Any,
    label: str,
    allowed: frozenset[str],
    required: frozenset[str],
) -> dict[str, Any]:
    if not isinstance(value, dict):
        raise ValueError(f"{label} must be an object.")
    keys = set(value)
    if not required.issubset(keys):
        raise ValueError(f"{label} is missing required fields.")
    if not keys.issubset(allowed):
        raise ValueError(f"{label} contains unexpected fields.")
    return value


def _is_int(value: Any) -> bool:
    return isinstance(value, int) and not isinstance(value, bool)


def _require_string(data: dict[str, Any], key: str, label: str) -> str:
    value = data.get(key)
    if not isinstance(value, str) or not value.strip():
        raise ValueError(f"{label}.{key} must be a non-empty string.")
    return value


def _require_optional_string(
    data: dict[str, Any], key: str, label: str
) -> None:
    if key in data and data[key] is not None:
        value = data[key]
        if not isinstance(value, str) or not value.strip():
            raise ValueError(f"{label}.{key} must be a non-empty string or null.")


def _require_int(
    data: dict[str, Any], key: str, label: str, *, minimum: int
) -> None:
    value = data.get(key)
    if not _is_int(value) or value < minimum:
        raise ValueError(f"{label}.{key} must be an integer >= {minimum}.")


def _require_bool(data: dict[str, Any], key: str, label: str) -> None:
    if not isinstance(data.get(key), bool):
        raise ValueError(f"{label}.{key} must be a boolean.")


def _require_datetime_string(
    data: dict[str, Any], key: str, label: str
) -> None:
    value = _require_string(data, key, label)
    try:
        datetime.fromisoformat(value)
    except ValueError as exc:
        raise ValueError(
            f"{label}.{key} must be an ISO date-time string."
        ) from exc


def _require_date_string(data: dict[str, Any], key: str, label: str) -> None:
    value = _require_string(data, key, label)
    try:
        date.fromisoformat(value)
    except ValueError as exc:
        raise ValueError(
            f"{label}.{key} must be an ISO date string."
        ) from exc


def _require_list(data: dict[str, Any], key: str, label: str) -> list[Any]:
    value = data.get(key)
    if not isinstance(value, list):
        raise ValueError(f"{label}.{key} must be a list.")
    return value


def _validate_room_summary(item: Any, label: str) -> None:
    obj = _validate_fields(
        item,
        label,
        _ROOM_SUMMARY_FIELDS,
        frozenset({"code", "type", "capacite", "disponible"}),
    )
    _require_string(obj, "code", label)
    _require_string(obj, "type", label)
    _require_int(obj, "capacite", label, minimum=1)
    _require_optional_string(obj, "departementNom", label)
    _require_bool(obj, "disponible", label)


def _validate_equipment_summary(item: Any, label: str) -> None:
    obj = _validate_fields(
        item,
        label,
        _EQ_SUMMARY_FIELDS,
        _EQ_SUMMARY_FIELDS,
    )
    _require_string(obj, "code", label)
    _require_string(obj, "nom", label)
    _require_string(obj, "categorieLibelle", label)
    _require_int(obj, "quantiteTotale", label, minimum=1)
    _require_int(obj, "quantiteDisponible", label, minimum=0)
    _require_bool(obj, "disponible", label)


def _validate_room_reservation(item: Any, label: str) -> None:
    obj = _validate_fields(
        item,
        label,
        _ROOM_RESERVATION_FIELDS,
        frozenset({"salleCode", "debut", "fin", "type", "statut"}),
    )
    _require_string(obj, "salleCode", label)
    _require_datetime_string(obj, "debut", label)
    _require_datetime_string(obj, "fin", label)
    _require_string(obj, "type", label)
    _require_string(obj, "statut", label)
    _require_optional_string(obj, "groupe", label)


def _validate_equipment_reservation(item: Any, label: str) -> None:
    obj = _validate_fields(
        item,
        label,
        _EQ_RESERVATION_FIELDS,
        _EQ_RESERVATION_FIELDS,
    )
    _require_string(obj, "equipementCode", label)
    _require_string(obj, "equipementNom", label)
    _require_int(obj, "quantite", label, minimum=1)
    _require_datetime_string(obj, "debut", label)
    _require_datetime_string(obj, "fin", label)
    _require_string(obj, "statut", label)


def _validate_timetable_entry(item: Any, label: str) -> None:
    obj = _validate_fields(
        item,
        label,
        _TIMETABLE_ENTRY_FIELDS,
        frozenset({"salleCode", "debut", "fin", "type", "statut"}),
    )
    _require_string(obj, "salleCode", label)
    _require_datetime_string(obj, "debut", label)
    _require_datetime_string(obj, "fin", label)
    _require_string(obj, "type", label)
    _require_string(obj, "statut", label)
    _require_optional_string(obj, "groupe", label)


def _validate_context_data(intent: str, data: Any) -> None:
    allowed, required = _CONTEXT_FIELDS[intent]
    obj = _validate_fields(data, f"{intent}.data", allowed, required)

    if intent == "NEXT_COURSE":
        _require_string(obj, "salleCode", intent)
        _require_datetime_string(obj, "debut", intent)
        _require_datetime_string(obj, "fin", intent)
        _require_string(obj, "type", intent)
        _require_string(obj, "statut", intent)
        _require_optional_string(obj, "groupe", intent)
    elif intent == "ROOM_AVAILABILITY":
        _require_datetime_string(obj, "debut", intent)
        _require_datetime_string(obj, "fin", intent)
        _require_optional_string(obj, "typeFiltre", intent)
        _require_optional_string(obj, "departementNom", intent)
        if "capaciteMin" in obj and obj["capaciteMin"] is not None:
            if not _is_int(obj["capaciteMin"]) or obj["capaciteMin"] < 1:
                raise ValueError(
                    f"{intent}.data.capaciteMin must be an integer >= 1 or null."
                )
        salles = _require_list(obj, "salles", intent)
        for index, item in enumerate(salles):
            _validate_room_summary(item, f"{intent}.data.salles[{index}]")
    elif intent == "EQUIPMENT_AVAILABILITY":
        _require_datetime_string(obj, "debut", intent)
        _require_datetime_string(obj, "fin", intent)
        _require_optional_string(obj, "categorieFiltre", intent)
        _require_optional_string(obj, "recherche", intent)
        equipements = _require_list(obj, "equipements", intent)
        for index, item in enumerate(equipements):
            _validate_equipment_summary(
                item, f"{intent}.data.equipements[{index}]"
            )
    elif intent == "MY_RESERVATIONS":
        room_reservations = _require_list(obj, "reservationsSalle", intent)
        for index, item in enumerate(room_reservations):
            _validate_room_reservation(
                item, f"{intent}.data.reservationsSalle[{index}]"
            )
        equipment_reservations = _require_list(
            obj, "reservationsEquipement", intent
        )
        for index, item in enumerate(equipment_reservations):
            _validate_equipment_reservation(
                item, f"{intent}.data.reservationsEquipement[{index}]"
            )
    elif intent == "MY_TIMETABLE":
        _require_date_string(obj, "lundi", intent)
        creneaux = _require_list(obj, "creneaux", intent)
        for index, item in enumerate(creneaux):
            _validate_timetable_entry(
                item, f"{intent}.data.creneaux[{index}]"
            )


class ChatContext(BaseModel):
    model_config = ConfigDict(extra="forbid")

    intent: ContextIntent
    generated_at: datetime
    data: dict[str, Any] = Field(default_factory=dict)

    @model_validator(mode="after")
    def validate_context_data(self) -> "ChatContext":
        _validate_context_data(self.intent, self.data)
        return self


class ChatRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    message: Annotated[
        str,
        StringConstraints(
            strip_whitespace=True,
            min_length=1,
            max_length=MAX_MESSAGE_CHARS,
        ),
    ]
    conversation_id: UUID | None = None
    context: ChatContext | None = None
    direct_reply: Annotated[
        str,
        StringConstraints(
            strip_whitespace=True,
            min_length=1,
            max_length=MAX_DIRECT_REPLY_CHARS,
        ),
    ] | None = None

    @model_validator(mode="after")
    def validate_context_or_direct_reply(self) -> "ChatRequest":
        if self.context is not None and self.direct_reply is not None:
            raise ValueError(
                "context and direct_reply are mutually exclusive."
            )
        if self.context is not None:
            serialized = json.dumps(
                self.context.model_dump(mode="json"),
                ensure_ascii=False,
                separators=(",", ":"),
            )
            if len(serialized) > MAX_CONTEXT_CHARS:
                raise ValueError("context is too large.")
        return self


class ChatResponse(BaseModel):
    reply: str
    model: str
    conversation_id: UUID


@router.post("/chat", response_model=ChatResponse, summary="Send a chat message")
async def chat(request_body: ChatRequest, request: Request) -> ChatResponse:
    service: ChatService = request.app.state.chat_service
    result = await service.send_message(
        request_body.message,
        conversation_id=(
            str(request_body.conversation_id)
            if request_body.conversation_id is not None
            else None
        ),
        context=(
            request_body.context.model_dump(mode="json")
            if request_body.context is not None
            else None
        ),
        direct_reply=request_body.direct_reply,
    )
    return ChatResponse(
        reply=result.reply,
        model=service.model,
        conversation_id=UUID(result.conversation_id),
    )
