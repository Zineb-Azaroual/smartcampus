from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import BaseModel, StringConstraints

from app.services.chat import ChatService

router = APIRouter(prefix="/api/v1", tags=["chat"])


class ChatRequest(BaseModel):
    message: Annotated[
        str,
        StringConstraints(strip_whitespace=True, min_length=1, max_length=4000),
    ]
    conversation_id: UUID | None = None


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
    )
    return ChatResponse(
        reply=result.reply,
        model=service.model,
        conversation_id=UUID(result.conversation_id),
    )
