from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Request, Response, status
from pydantic import BaseModel

from app.services.chat import ChatService
from app.services.conversations import Conversation

router = APIRouter(prefix="/api/v1", tags=["conversations"])


class ConversationMessage(BaseModel):
    role: Literal["user", "assistant"]
    content: str


class ConversationResponse(BaseModel):
    conversation_id: UUID
    messages: list[ConversationMessage]
    message_count: int


def _to_response(conversation: Conversation) -> ConversationResponse:
    messages = [
        ConversationMessage(role=message.role.value, content=message.content)
        for message in conversation.messages
    ]
    return ConversationResponse(
        conversation_id=UUID(conversation.id),
        messages=messages,
        message_count=len(messages),
    )


@router.post(
    "/conversations",
    response_model=ConversationResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Create a conversation",
)
def create_conversation(request: Request) -> ConversationResponse:
    service: ChatService = request.app.state.chat_service
    return _to_response(service.create_conversation())


@router.get(
    "/conversations/{conversation_id}",
    response_model=ConversationResponse,
    summary="Get a conversation",
)
def get_conversation(
    conversation_id: UUID, request: Request
) -> ConversationResponse:
    service: ChatService = request.app.state.chat_service
    return _to_response(service.get_conversation(str(conversation_id)))


@router.delete(
    "/conversations/{conversation_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Delete a conversation",
)
def delete_conversation(conversation_id: UUID, request: Request) -> Response:
    service: ChatService = request.app.state.chat_service
    service.delete_conversation(str(conversation_id))
    return Response(status_code=status.HTTP_204_NO_CONTENT)
