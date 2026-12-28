package com.smartcampus.ai;

/** Résultat d'une lecture de données campus : contexte minimal ou réponse directe. */
public record ChatContextResult(AiContextDtos.ChatContext context, String directReply) {

    public static ChatContextResult of(AiContextDtos.ChatContext context) {
        return new ChatContextResult(context, null);
    }

    public static ChatContextResult reply(String directReply) {
        return new ChatContextResult(null, directReply);
    }

    public static ChatContextResult none() {
        return new ChatContextResult(null, null);
    }

    public boolean hasDirectReply() {
        return directReply != null;
    }
}
