package com.smartcampus.ai.intent;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChatTextNormalizerTest {

    @Test
    void normalizesFrenchAccentsApostrophesPunctuationAndWhitespace() {
        String normalized = ChatTextNormalizer.normalize(
                "  ÉCOLE d'été — Salle A1, 2026-01-15 à 10h30 ! ");

        assertThat(normalized).isEqualTo("ecole d ete salle a1 2026-01-15 a 10h30");
    }

    @Test
    void preservesDigitsCodesDatesTimesAndHyphens() {
        String normalized = ChatTextNormalizer.normalize(
                "DS-01 / Info 2 : 15/03/2026 de 08:30 à 12:45");

        assertThat(normalized).contains("ds-01", "info 2", "15/03/2026", "08:30", "12:45");
    }

    @Test
    void handlesNullAndBlankSafely() {
        assertThat(ChatTextNormalizer.normalize(null)).isEmpty();
        assertThat(ChatTextNormalizer.normalize("   ")).isEmpty();
    }
}
