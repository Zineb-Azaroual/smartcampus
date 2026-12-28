package com.smartcampus.ai.intent;

import com.smartcampus.equipement.CategorieEquipement;
import com.smartcampus.room.TypeSalle;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Paramètres déterministes extraits d'un message.
 * {@code clarification} non nul signifie que la demande est incomplète,
 * ambiguë ou invalide et qu'une réponse directe doit être renvoyée sans LLM.
 */
public record ParsedChatQuery(
        LocalDateTime debut,
        LocalDateTime fin,
        LocalDate dateReference,
        String roomCodeHint,
        TypeSalle roomType,
        Integer capaciteMin,
        String departementHint,
        CategorieEquipement equipmentCategory,
        String equipmentSearch,
        String clarification,
        String normalizedMessage) {

    public boolean hasClarification() {
        return clarification != null;
    }

    public static ParsedChatQuery clarification(String message, String normalizedMessage) {
        return new ParsedChatQuery(null, null, null, null, null, null, null, null, null,
                message, normalizedMessage);
    }
}
