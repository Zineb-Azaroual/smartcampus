package com.smartcampus.ai.intent;

import com.smartcampus.equipement.CategorieEquipement;
import com.smartcampus.room.TypeSalle;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extraction et validation déterministes des paramètres de requête.
 * Aucune date, heure ou filtre n'est inventé : les informations manquantes
 * produisent une clarification.
 */
@Component
public class ChatQueryParser {

    private static final Duration DUREE_MAX = Duration.ofHours(12);
    private static final int CAPACITE_MAX = 2000;

    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern SLASH_DATE = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})/(\\d{4})\\b");
    private static final Pattern RELATIVE_DATE = Pattern.compile(
            "\\b(surlendemain|apres[- ]?demain|demain|aujourd\\s+hui|today|tomorrow)\\b");
    private static final Pattern WEEKDAY = Pattern.compile(
            "\\b(lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");

    private static final Pattern TIME_H_COLON = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*(?::|h)\\s*(\\d{2})?(?!\\d)");
    private static final Pattern TIME_AMPM = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*(am|pm)\\b");
    private static final Pattern TIME_WORD = Pattern.compile("\\b(midi|minuit|noon|midnight)\\b");
    private static final Pattern TIME_PLAIN_RANGE = Pattern.compile(
            "\\b(?:de|entre)\\s+(\\d{1,2})\\s*(?:h|heures?)?\\s*(?:a|et|-)\\s*(\\d{1,2})\\s*(?:h|heures?)?\\b"
                    + "(?!\\s*(?:places?|personnes?|etudiants?|seats?|people))");

    private static final Pattern ROOM_CODE_HINT = Pattern.compile(
            "\\b(?!h[0-9])(amphi\\s*[0-9]{1,2}|amphitheatre|info\\s*[0-9]{1,2}|[a-z][0-9]{1,3})\\b");
    private static final Pattern AMPHI_TYPE = Pattern.compile("\\b(?:amphis?|amphitheatre|auditoriums?)\\b");
    private static final Pattern SALLE_INFO_TYPE = Pattern.compile(
            "\\bsalles?\\s+(?:de\\s+)?(?:info|informatiques?|machines?)\\b");
    private static final Pattern SALLE_COURS_TYPE = Pattern.compile(
            "\\bsalles?\\s+(?:de\\s+)?(?:cours|classe)\\b|\\bclassrooms?\\b");

    private static final Pattern CAPACITY_EXPLICIT = Pattern.compile(
            "\\b(?:capacite(?:\\s+minimale?)?|au\\s+moins|minimum)\\s*(?:de\\s+)?(\\d{1,5})\\b");
    private static final Pattern CAPACITY_UNIT = Pattern.compile(
            "\\b(\\d{1,5})\\s*(?:places?|personnes?|etudiants?|seats?|people)\\b");

    private static final Pattern DEPARTMENT_PREFIX = Pattern.compile("\\b(?:departement|dept|department)\\b(.*)");
    private static final Pattern DEPARTMENT_STOP = Pattern.compile(
            "\\b(?:libres?|disponibles?|dispo|pour|avec|capacite|au\\s+moins|minimum|"
                    + "aujourd\\s+hui|demain|apres[- ]?demain|semaine|today|tomorrow|"
                    + "\\d{1,2}\\s*(?:h|:)|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{4})\\b");

    private static final Pattern EQUIPMENT_CODE_HINT = Pattern.compile("\\b([a-z]{2,5}-[0-9]{2,})\\b");
    private static final List<Pattern> EQUIPMENT_HINTS = List.of(
            Pattern.compile("\\b(?:data\\s*show|datashow|videoprojecteurs?|video\\s*projecteurs?|projecteurs?)\\b"),
            Pattern.compile("\\b(?:ecrans?\\s+de\\s+projection|ecrans?)\\b"),
            Pattern.compile("\\b(?:microphones?|micros?)\\b"),
            Pattern.compile("\\b(?:tables?\\s+pliantes?|tables?)\\b"),
            Pattern.compile("\\bchaises?(?:\\s+supplementaires?)?\\b"),
            Pattern.compile("\\b(?:ordinateurs?\\s+portables?|ordinateurs?|portables?|ordis?|pc)\\b"),
            Pattern.compile("\\b(?:rallonges?|multiprises?)\\b"),
            Pattern.compile("\\b(?:bureaux?\\s+mobiles?|bureaux?)\\b"));

    private final Clock clock;

    public ChatQueryParser(Clock clock) {
        this.clock = clock;
    }

    public ParsedChatQuery parse(String message, ChatIntent intent) {
        String normalized = ChatTextNormalizer.normalize(message);
        return switch (intent) {
            case NEXT_COURSE, MY_RESERVATIONS -> new ParsedChatQuery(null, null, null, null, null,
                    null, null, null, null, null, normalized);
            case MY_TIMETABLE -> parseTimetable(normalized);
            case ROOM_AVAILABILITY -> parseRoomAvailability(normalized);
            case EQUIPMENT_AVAILABILITY -> parseEquipmentAvailability(normalized);
            case GENERAL_CHAT -> new ParsedChatQuery(null, null, null, null, null, null,
                    null, null, null, null, normalized);
        };
    }

    private ParsedChatQuery parseTimetable(String normalized) {
        DateResult dateResult = extractDate(normalized);
        if (dateResult.error != null) {
            return ParsedChatQuery.clarification(dateResult.error, normalized);
        }
        LocalDate reference = dateResult.date;
        if (reference == null) {
            if (normalized.contains("semaine prochaine") || normalized.contains("next week")) {
                reference = LocalDate.now(clock).plusWeeks(1);
            }
        }
        return new ParsedChatQuery(null, null, reference, null, null, null, null,
                null, null, null, normalized);
    }

    private ParsedChatQuery parseRoomAvailability(String normalized) {
        DateResult dateResult = extractDate(normalized);
        if (dateResult.error != null) {
            return ParsedChatQuery.clarification(dateResult.error, normalized);
        }
        TimeResult timeResult = extractTimes(normalized);
        if (timeResult.error != null) {
            return ParsedChatQuery.clarification(timeResult.error, normalized);
        }
        SlotValidation slot = validateSlot(dateResult.date, timeResult.times, normalized);
        if (slot.clarification != null) {
            return ParsedChatQuery.clarification(slot.clarification, normalized);
        }

        String roomCode = extractRoomCode(normalized);
        if (roomCode != null && roomCode.isEmpty()) {
            return ParsedChatQuery.clarification(
                    "Plusieurs salles sont mentionnées. Précisez une seule salle à la fois.", normalized);
        }
        TypeResult<TypeSalle> roomType = extractRoomType(normalized);
        if (roomType.error != null) {
            return ParsedChatQuery.clarification(roomType.error, normalized);
        }
        CapacityResult capacity = extractCapacity(normalized);
        if (capacity.error != null) {
            return ParsedChatQuery.clarification(capacity.error, normalized);
        }
        String departmentHint = extractDepartmentHint(normalized);

        return new ParsedChatQuery(slot.debut, slot.fin, null, roomCode, roomType.value,
                capacity.value, departmentHint, null, null, null, normalized);
    }

    private ParsedChatQuery parseEquipmentAvailability(String normalized) {
        DateResult dateResult = extractDate(normalized);
        if (dateResult.error != null) {
            return ParsedChatQuery.clarification(dateResult.error, normalized);
        }
        TimeResult timeResult = extractTimes(normalized);
        if (timeResult.error != null) {
            return ParsedChatQuery.clarification(timeResult.error, normalized);
        }
        SlotValidation slot = validateSlot(dateResult.date, timeResult.times, normalized);
        if (slot.clarification != null) {
            return ParsedChatQuery.clarification(slot.clarification, normalized);
        }

        TypeResult<CategorieEquipement> category = extractEquipmentCategory(normalized);
        if (category.error != null) {
            return ParsedChatQuery.clarification(category.error, normalized);
        }
        String search = extractEquipmentSearch(normalized);
        if (search != null && search.isEmpty()) {
            return ParsedChatQuery.clarification(
                    "Plusieurs équipements sont mentionnés. Précisez un seul équipement à la fois.", normalized);
        }

        return new ParsedChatQuery(slot.debut, slot.fin, null, null, null, null, null,
                category.value, search, null, normalized);
    }

    // ---------------------------------------------------------------- date / heure

    private record DateResult(LocalDate date, String error) {
    }

    private record RawTime(int position, LocalTime time) {
    }

    private record TimeResult(List<LocalTime> times, String error) {
    }

    private record SlotValidation(LocalDateTime debut, LocalDateTime fin, String clarification) {
    }

    private DateResult extractDate(String normalized) {
        Set<LocalDate> dates = new LinkedHashSet<>();

        Matcher iso = ISO_DATE.matcher(normalized);
        while (iso.find()) {
            try {
                dates.add(LocalDate.of(Integer.parseInt(iso.group(1)),
                        Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3))));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateResult(null, "Date invalide : « " + iso.group() + " ». Utilisez une date réelle au format AAAA-MM-JJ.");
            }
        }
        Matcher slash = SLASH_DATE.matcher(normalized);
        while (slash.find()) {
            try {
                dates.add(LocalDate.of(Integer.parseInt(slash.group(3)),
                        Integer.parseInt(slash.group(2)), Integer.parseInt(slash.group(1))));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateResult(null, "Date invalide : « " + slash.group() + " ». Utilisez une date réelle au format JJ/MM/AAAA.");
            }
        }

        LocalDate today = LocalDate.now(clock);
        Matcher relative = RELATIVE_DATE.matcher(normalized);
        while (relative.find()) {
            String token = relative.group(1);
            if (token.startsWith("apres") || token.equals("surlendemain")) {
                dates.add(today.plusDays(2));
            } else if (token.equals("demain") || token.equals("tomorrow")) {
                dates.add(today.plusDays(1));
            } else {
                dates.add(today);
            }
        }
        Matcher weekday = WEEKDAY.matcher(normalized);
        while (weekday.find()) {
            DayOfWeek day = parseWeekday(weekday.group(1));
            boolean next = isNextWeekday(normalized, weekday.start(), weekday.end());
            LocalDate candidate = next
                    ? today.with(TemporalAdjusters.next(day))
                    : today.with(TemporalAdjusters.nextOrSame(day));
            dates.add(candidate);
        }

        if (dates.size() > 1) {
            return new DateResult(null,
                    "Plusieurs dates différentes ont été comprises. Précisez une seule date pour votre demande.");
        }
        return new DateResult(dates.isEmpty() ? null : dates.iterator().next(), null);
    }

    private static DayOfWeek parseWeekday(String token) {
        return switch (token) {
            case "lundi", "monday" -> DayOfWeek.MONDAY;
            case "mardi", "tuesday" -> DayOfWeek.TUESDAY;
            case "mercredi", "wednesday" -> DayOfWeek.WEDNESDAY;
            case "jeudi", "thursday" -> DayOfWeek.THURSDAY;
            case "vendredi", "friday" -> DayOfWeek.FRIDAY;
            case "samedi", "saturday" -> DayOfWeek.SATURDAY;
            default -> DayOfWeek.SUNDAY;
        };
    }

    private static boolean isNextWeekday(String normalized, int start, int end) {
        String before = normalized.substring(0, start);
        String after = normalized.substring(end);
        return Pattern.compile("(?:prochain(?:e)?|next)\\s+$").matcher(before).find()
                || Pattern.compile("^\\s+(?:prochain(?:e)?|next)\\b").matcher(after).find();
    }

    private TimeResult extractTimes(String normalized) {
        List<RawTime> raw = new ArrayList<>();

        Matcher hm = TIME_H_COLON.matcher(normalized);
        while (hm.find()) {
            int hour = Integer.parseInt(hm.group(1));
            int minute = hm.group(2) == null ? 0 : Integer.parseInt(hm.group(2));
            if (hour > 23 || minute > 59) {
                return new TimeResult(List.of(), "Heure invalide : « " + hm.group().trim() + " ».");
            }
            raw.add(new RawTime(hm.start(), LocalTime.of(hour, minute)));
        }
        Matcher ampm = TIME_AMPM.matcher(normalized);
        while (ampm.find()) {
            int hour = Integer.parseInt(ampm.group(1));
            if (hour < 1 || hour > 12) {
                return new TimeResult(List.of(), "Heure invalide : « " + ampm.group().trim() + " ».");
            }
            boolean pm = ampm.group(2).equals("pm");
            int hour24 = (hour % 12) + (pm ? 12 : 0);
            raw.add(new RawTime(ampm.start(), LocalTime.of(hour24, 0)));
        }
        Matcher word = TIME_WORD.matcher(normalized);
        while (word.find()) {
            int hour = word.group(1).equals("midi") || word.group(1).equals("noon") ? 12 : 0;
            raw.add(new RawTime(word.start(), LocalTime.of(hour, 0)));
        }

        raw.sort(Comparator.comparingInt(RawTime::position));

        if (raw.size() < 2) {
            Matcher plain = TIME_PLAIN_RANGE.matcher(normalized);
            if (plain.find()) {
                int hour1 = Integer.parseInt(plain.group(1));
                int hour2 = Integer.parseInt(plain.group(2));
                if (hour1 > 23 || hour2 > 23) {
                    return new TimeResult(List.of(), "Heure invalide : « " + plain.group().trim() + " ».");
                }
                raw.clear();
                raw.add(new RawTime(plain.start(), LocalTime.of(hour1, 0)));
                raw.add(new RawTime(plain.start() + 1, LocalTime.of(hour2, 0)));
            }
        }

        if (raw.size() > 2) {
            return new TimeResult(List.of(),
                    "Plusieurs heures ont été comprises. Précisez un seul créneau avec une heure de début et une heure de fin.");
        }
        List<LocalTime> times = raw.stream().map(RawTime::time).toList();
        return new TimeResult(times, null);
    }

    private SlotValidation validateSlot(LocalDate date, List<LocalTime> times, String normalized) {
        if (date == null && times.isEmpty()) {
            return invalid(normalized,
                    "Précisez la date et les heures de début et de fin du créneau (par exemple : demain de 10h à 12h).");
        }
        if (date == null) {
            return invalid(normalized,
                    "Précisez la date du créneau (par exemple : aujourd'hui, demain ou 2026-01-15).");
        }
        if (times.isEmpty()) {
            return invalid(normalized,
                    "Précisez les heures de début et de fin du créneau (par exemple : de 10h à 12h).");
        }
        if (times.size() == 1) {
            return invalid(normalized,
                    "Précisez l'heure de fin du créneau (par exemple : de 10h à 12h).");
        }

        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today)) {
            return invalid(normalized, "La date doit être aujourd'hui ou dans le futur.");
        }
        if (date.isAfter(today.plusYears(1))) {
            return invalid(normalized,
                    "La date est trop lointaine : choisissez une date dans les 12 prochains mois.");
        }

        LocalDateTime debut = date.atTime(times.get(0));
        LocalDateTime fin = date.atTime(times.get(1));
        if (!fin.isAfter(debut)) {
            return invalid(normalized, "L'heure de fin doit être après l'heure de début.");
        }
        if (Duration.between(debut, fin).compareTo(DUREE_MAX) > 0) {
            return invalid(normalized, "Le créneau ne doit pas dépasser 12 heures.");
        }
        if (debut.isBefore(LocalDateTime.now(clock))) {
            return invalid(normalized, "Le créneau ne peut pas commencer dans le passé.");
        }
        return new SlotValidation(debut, fin, null);
    }

    private static SlotValidation invalid(String normalized, String message) {
        return new SlotValidation(null, null, message);
    }

    // ---------------------------------------------------------------- filtres salles / équipements

    private static String extractRoomCode(String normalized) {
        Set<String> codes = new LinkedHashSet<>();
        Matcher matcher = ROOM_CODE_HINT.matcher(normalized);
        while (matcher.find()) {
            codes.add(matcher.group(1).trim());
        }
        if (codes.isEmpty()) {
            return null;
        }
        if (codes.size() > 1) {
            return "";
        }
        return codes.iterator().next();
    }

    private record TypeResult<T>(T value, String error) {
    }

    private static TypeResult<TypeSalle> extractRoomType(String normalized) {
        EnumSet<TypeSalle> types = EnumSet.noneOf(TypeSalle.class);
        if (AMPHI_TYPE.matcher(normalized).find()) {
            types.add(TypeSalle.AMPHI);
        }
        if (SALLE_INFO_TYPE.matcher(normalized).find()) {
            types.add(TypeSalle.SALLE_INFO);
        }
        if (SALLE_COURS_TYPE.matcher(normalized).find()) {
            types.add(TypeSalle.SALLE_COURS);
        }
        if (types.size() > 1) {
            return new TypeResult<>(null,
                    "Précisez un seul type de salle : salle de cours, salle informatique ou amphi.");
        }
        return new TypeResult<>(types.isEmpty() ? null : types.iterator().next(), null);
    }

    private record CapacityResult(Integer value, String error) {
    }

    private static CapacityResult extractCapacity(String normalized) {
        Set<Integer> capacities = new LinkedHashSet<>();
        Matcher explicit = CAPACITY_EXPLICIT.matcher(normalized);
        while (explicit.find()) {
            capacities.add(Integer.parseInt(explicit.group(1)));
        }
        Matcher unit = CAPACITY_UNIT.matcher(normalized);
        while (unit.find()) {
            capacities.add(Integer.parseInt(unit.group(1)));
        }
        if (capacities.size() > 1) {
            return new CapacityResult(null,
                    "Plusieurs capacités différentes ont été comprises. Précisez une seule capacité minimale.");
        }
        if (capacities.isEmpty()) {
            return new CapacityResult(null, null);
        }
        int value = capacities.iterator().next();
        if (value < 1 || value > CAPACITE_MAX) {
            return new CapacityResult(null,
                    "La capacité doit être comprise entre 1 et " + CAPACITE_MAX + " places.");
        }
        return new CapacityResult(value, null);
    }

    private static String extractDepartmentHint(String normalized) {
        Matcher matcher = DEPARTMENT_PREFIX.matcher(normalized);
        if (!matcher.find()) {
            return null;
        }
        String rest = matcher.group(1).trim();
        rest = rest.replaceFirst("^(?:de|du|d|des)\\s+", "");
        Matcher stop = DEPARTMENT_STOP.matcher(rest);
        if (stop.find()) {
            rest = rest.substring(0, stop.start()).trim();
        }
        return rest.isEmpty() ? null : rest;
    }

    private static TypeResult<CategorieEquipement> extractEquipmentCategory(String normalized) {
        EnumSet<CategorieEquipement> categories = EnumSet.noneOf(CategorieEquipement.class);
        if (Pattern.compile("\\baudiovisuel(?:le|s)?\\b").matcher(normalized).find()) {
            categories.add(CategorieEquipement.AUDIOVISUEL);
        }
        if (Pattern.compile("\\bmobiliers?\\b").matcher(normalized).find()) {
            categories.add(CategorieEquipement.MOBILIER);
        }
        if (Pattern.compile("\\binformatiques?\\b").matcher(normalized).find()) {
            categories.add(CategorieEquipement.INFORMATIQUE);
        }
        if (Pattern.compile("\\blaboratoires?\\b").matcher(normalized).find()) {
            categories.add(CategorieEquipement.LABORATOIRE);
        }
        if (Pattern.compile("\\b(?:categorie\\s+autres?|(?:equipements?|materiels?)\\s+autres?|autres?\\s+(?:equipements?|materiels?))\\b")
                .matcher(normalized).find()) {
            categories.add(CategorieEquipement.AUTRE);
        }
        if (categories.size() > 1) {
            return new TypeResult<>(null,
                    "Précisez une seule catégorie d'équipement : audiovisuel, mobilier, informatique ou laboratoire.");
        }
        return new TypeResult<>(categories.isEmpty() ? null : categories.iterator().next(), null);
    }

    private static String extractEquipmentSearch(String normalized) {
        Set<String> codes = new LinkedHashSet<>();
        Matcher codeMatcher = EQUIPMENT_CODE_HINT.matcher(normalized);
        while (codeMatcher.find()) {
            codes.add(codeMatcher.group(1));
        }
        if (codes.size() > 1) {
            return "";
        }
        if (codes.size() == 1) {
            return codes.iterator().next();
        }

        Set<String> hints = new LinkedHashSet<>();
        for (Pattern pattern : EQUIPMENT_HINTS) {
            Matcher matcher = pattern.matcher(normalized);
            if (matcher.find()) {
                String matched = matcher.group();
                hints.add(toEquipmentHint(matched));
            }
        }
        if (hints.size() > 1) {
            return "";
        }
        return hints.isEmpty() ? null : hints.iterator().next();
    }

    private static String toEquipmentHint(String matched) {
        if (matched.contains("data") || matched.contains("show")) {
            return "data show";
        }
        if (matched.contains("projecteur")) {
            return "projecteur";
        }
        if (matched.startsWith("ecran")) {
            return "ecran";
        }
        if (matched.startsWith("micro")) {
            return "microphone";
        }
        if (matched.startsWith("table")) {
            return "table";
        }
        if (matched.startsWith("chaise")) {
            return "chaise";
        }
        if (matched.startsWith("ordi") || matched.startsWith("portable") || matched.equals("pc")) {
            return "ordinateur";
        }
        if (matched.startsWith("rallonge") || matched.startsWith("multiprise")) {
            return "rallonge";
        }
        if (matched.startsWith("bureau")) {
            return "bureau";
        }
        return matched;
    }
}
