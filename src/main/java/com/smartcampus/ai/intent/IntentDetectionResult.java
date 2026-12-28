package com.smartcampus.ai.intent;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Result of deterministic intent detection. */
public record IntentDetectionResult(
        ChatIntent intent,
        boolean ambiguous,
        Set<ChatIntent> candidates) {

    public IntentDetectionResult {
        candidates = Collections.unmodifiableSet(new LinkedHashSet<>(candidates));
    }

    public static IntentDetectionResult single(ChatIntent intent) {
        return new IntentDetectionResult(intent, false, Set.of(intent));
    }

    public static IntentDetectionResult ambiguous(Set<ChatIntent> candidates) {
        return new IntentDetectionResult(ChatIntent.GENERAL_CHAT, true, candidates);
    }
}
