package com.smartcampus.ai.intent;

import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Détection d'intention purement lexicale et déterministe (aucun appel LLM).
 *
 * <p>Précédences explicites en cas de recouvrement :
 * <ul>
 *     <li>NEXT_COURSE est prioritaire sur MY_TIMETABLE ;</li>
 *     <li>MY_RESERVATIONS est prioritaire sur ROOM_AVAILABILITY et EQUIPMENT_AVAILABILITY ;</li>
 *     <li>une question « comment faire » sans mot de disponibilité reste GENERAL_CHAT ;</li>
 *     <li>les autres doubles correspondances (ex. salle + équipement) sont ambiguës et demandent une clarification.</li>
 * </ul>
 */
@Component
public class ChatIntentDetector {

    private static final List<Pattern> NEXT_COURSE = List.of(
            Pattern.compile("\\bprochain(?:e)?\\s+(?:cours|seance|classe|amphi)\\b"),
            Pattern.compile("\\b(?:cours|seance|classe)\\s+suivant(?:e)?\\b"),
            Pattern.compile("\\bquand\\s+(?:est|se\\s+tient|ai\\s+je|j\\s+ai|aurai\\s+je|vais\\s+je\\s+avoir)\\b(?:\\s+\\w+){0,4}\\s+(?:cours|seance|classe)\\b"),
            Pattern.compile("\\b(?:what|when)\\s+is\\s+my\\s+next\\s+(?:class|course|lecture)\\b"),
            Pattern.compile("\\bnext\\s+(?:class|course|lecture)\\b"));

    private static final List<Pattern> MY_TIMETABLE = List.of(
            Pattern.compile("\\bemploi\\s+(?:du|de)\\s+temps\\b"),
            Pattern.compile("\\bplanning\\b"),
            Pattern.compile("\\btimetable\\b"),
            Pattern.compile("\\bschedule\\b"),
            Pattern.compile("\\bmes\\s+cours\\b"),
            Pattern.compile("\\bma\\s+semaine\\b"),
            Pattern.compile("\\b(?:mon|mes)\\s+horaires?\\b"),
            Pattern.compile("\\bcours\\s+de\\s+la\\s+semaine\\b"));

    private static final List<Pattern> MY_RESERVATIONS = List.of(
            Pattern.compile("\\b(?:mes|my)\\s+(?:reservations?|bookings?|demandes?|resas?)\\b"),
            Pattern.compile("\\b(?:ma|mon)\\s+(?:reservation|demande|resa)\\b"),
            Pattern.compile("\\b(?:statut|etat)\\s+de\\s+(?:ma|mes)\\s+(?:reservations?|demandes?|resas?)\\b"),
            Pattern.compile("\\bquelles?\\s+(?:reservations?|demandes?)\\s+(?:ai\\s+je|j\\s+ai)\\b"),
            Pattern.compile("\\bqu\\s+ai\\s+je\\s+reserve\\b|\\bqu\\s+est\\s+ce\\s+que\\s+j\\s+ai\\s+reserve\\b"),
            Pattern.compile("\\b(?:ai\\s+je|j\\s+ai)\\s+(?:des\\s+|une\\s+)?(?:reservations?|demandes?)\\b"),
            Pattern.compile("\\bai\\s+je\\s+reserve\\b"));

    private static final Pattern AVAILABILITY_CUE = Pattern.compile(
            "\\b(?:libres?|disponibles?|dispo|disponibilites?|available|availability|free)\\b");

    private static final Pattern OCCUPANCY_CUE = Pattern.compile(
            "\\b(?:occupees?|occupes?|reservees?|reserves?|prises?|utilisees?|busy|occupied|taken)\\b");

    private static final Pattern HOW_TO = Pattern.compile(
            "^(?:comment\\b|how\\s+(?:do|can|to)\\b)");

    private static final Pattern ROOM_NOUN = Pattern.compile(
            "\\b(?:salles?|amphis?|amphitheatre|rooms?|classrooms?)\\b");

    private static final Pattern ROOM_CODE = Pattern.compile(
            "\\b(?!h[0-9])(?:amphi\\s*[0-9]{1,2}|amphitheatre|info\\s*[0-9]{1,2}|[a-z][0-9]{1,3})\\b");

    private static final Pattern ROOM_LISTING = Pattern.compile(
            "^(?:(?:les|des|quelles?|quels|toutes\\s+les|liste\\s+des|affiche(?:z)?|montre(?:z)?|trouve(?:z)?|cherche(?:z)?|je\\s+cherche|je\\s+voudrais|je\\s+veux|j\\s+aimerais|besoin\\s+d|avez\\s+vous|disposez\\s+vous)\\b(?:\\s+(?:une|un|des|les|de|d))?\\s*)?(?:salles?|amphis?|amphitheatre)\\b");

    private static final Pattern SLOT_CUE = Pattern.compile(
            "(?<!\\d)\\d{1,2}\\s*(?::|h)|\\b(?:aujourd\\s+hui|demain|apres[- ]?demain|surlendemain|today|tomorrow)\\b|\\b\\d{4}-\\d{2}-\\d{2}\\b");

    private static final Pattern EQUIPMENT_KEYWORD = Pattern.compile(
            "\\b(?:equipements?|materiels?|equipment|data\\s*show|datashow|videoprojecteurs?|video\\s*projecteurs?|projecteurs?|ecrans?\\s+de\\s+projection|microphones?|micros?|tables?\\s+pliante?s?|chaises?(?:\\s+supplementaires?)?|ordinateurs?(?:\\s+portables?)?|portables?|rallonges?|multiprises?|bureaux?\\s+mobiles?)\\b"
                    + "|\\b(?:equipements?|materiels?)\\s+(?:audiovisuel(?:le|s)?|mobiliers?|informatiques?|laboratoires?|autres?)\\b"
                    + "|\\bcategorie\\s+(?:audiovisuel(?:le|s)?|mobiliers?|informatiques?|laboratoires?|autres?)\\b");

    private static final Pattern EQUIPMENT_CODE = Pattern.compile("\\b[a-z]{2,5}-[0-9]{2,}\\b");

    private static final Pattern EQUIPMENT_QUERY_CUE = Pattern.compile(
            "\\b(?:quels?|quelles?|liste\\s+des|affiche(?:z)?|montre(?:z)?|avez\\s+vous|disposez\\s+vous|combien|"
                    + "je\\s+cherche|je\\s+veux|je\\s+voudrais|j\\s+aimerais|besoin\\s+d|what|which|do\\s+you\\s+have)\\b");

    public IntentDetectionResult detect(String message) {
        String normalized = ChatTextNormalizer.normalize(message);
        if (normalized.isEmpty()) {
            return IntentDetectionResult.single(ChatIntent.GENERAL_CHAT);
        }
        if (HOW_TO.matcher(normalized).find() && !AVAILABILITY_CUE.matcher(normalized).find()) {
            return IntentDetectionResult.single(ChatIntent.GENERAL_CHAT);
        }

        EnumSet<ChatIntent> matches = EnumSet.noneOf(ChatIntent.class);
        if (matchesAny(normalized, NEXT_COURSE)) {
            matches.add(ChatIntent.NEXT_COURSE);
        }
        if (matchesAny(normalized, MY_TIMETABLE)) {
            matches.add(ChatIntent.MY_TIMETABLE);
        }
        if (matchesAny(normalized, MY_RESERVATIONS)) {
            matches.add(ChatIntent.MY_RESERVATIONS);
        }
        if (isEquipmentAvailability(normalized)) {
            matches.add(ChatIntent.EQUIPMENT_AVAILABILITY);
        }
        if (isRoomAvailability(normalized)) {
            matches.add(ChatIntent.ROOM_AVAILABILITY);
        }

        // Précédences explicites.
        if (matches.contains(ChatIntent.NEXT_COURSE)) {
            matches.remove(ChatIntent.MY_TIMETABLE);
        }
        if (matches.contains(ChatIntent.MY_RESERVATIONS)) {
            matches.remove(ChatIntent.ROOM_AVAILABILITY);
            matches.remove(ChatIntent.EQUIPMENT_AVAILABILITY);
        }

        if (matches.isEmpty()) {
            return IntentDetectionResult.single(ChatIntent.GENERAL_CHAT);
        }
        if (matches.size() == 1) {
            return IntentDetectionResult.single(matches.iterator().next());
        }
        Set<ChatIntent> candidates = new LinkedHashSet<>(matches);
        return IntentDetectionResult.ambiguous(candidates);
    }

    private static boolean isRoomAvailability(String normalized) {
        boolean roomNoun = ROOM_NOUN.matcher(normalized).find();
        boolean roomCode = ROOM_CODE.matcher(normalized).find();
        if (!roomNoun && !roomCode) {
            return false;
        }
        boolean cue = AVAILABILITY_CUE.matcher(normalized).find()
                || OCCUPANCY_CUE.matcher(normalized).find();
        boolean listing = ROOM_LISTING.matcher(normalized).find();
        boolean slot = SLOT_CUE.matcher(normalized).find();
        return cue || listing || slot;
    }

    private static boolean isEquipmentAvailability(String normalized) {
        boolean keyword = EQUIPMENT_KEYWORD.matcher(normalized).find();
        boolean code = EQUIPMENT_CODE.matcher(normalized).find();
        if (!keyword && !code) {
            return false;
        }
        if (code) {
            return true;
        }
        return AVAILABILITY_CUE.matcher(normalized).find()
                || EQUIPMENT_QUERY_CUE.matcher(normalized).find()
                || SLOT_CUE.matcher(normalized).find();
    }

    private static boolean matchesAny(String normalized, List<Pattern> patterns) {
        for (Pattern pattern : patterns) {
            if (pattern.matcher(normalized).find()) {
                return true;
            }
        }
        return false;
    }
}
