package com.smartcampus.ai.intent;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normalisation déterministe des messages français/anglais :
 * minuscules (Locale.FRENCH), suppression des accents, apostrophes et ponctuation,
 * conservation des chiffres, codes, dates (YYYY-MM-DD, dd/MM/yyyy), heures (HH:mm) et tirets.
 */
public final class ChatTextNormalizer {

    private ChatTextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String lower = value.toLowerCase(Locale.FRENCH);
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        String withoutAccents = decomposed.replaceAll("\\p{M}+", "");
        String withSpaces = withoutAccents
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .replace('\'', ' ')
                // Un tiret entre deux lettres sépare des mots français (ai-je, après-midi)
                // sans casser les codes (DS-01), dates ISO (2026-01-15) ni heures.
                .replaceAll("(?<=[a-z])-(?=[a-z])", " ")
                .replaceAll("[^a-z0-9\\s:/-]", " ");
        return withSpaces.replaceAll("\\s+", " ").trim();
    }
}
