package com.smartcampus.ai.intent;

import com.smartcampus.equipement.CategorieEquipement;
import com.smartcampus.room.TypeSalle;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ChatQueryParserTest {

    /** Mardi 10 mars 2026, 09:00 UTC. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-10T09:00:00Z"), ZoneOffset.UTC);
    private final ChatQueryParser parser = new ChatQueryParser(CLOCK);

    @Test
    void parsesTomorrowRange() {
        ParsedChatQuery query = parseRoom("Quelles salles sont libres demain de 10h à 12h ?");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 10, 0));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 11, 12, 0));
    }

    @Test
    void parsesTodayWithMinutes() {
        ParsedChatQuery query = parseRoom("salles libres aujourd'hui de 14h30 à 16h15");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 10, 14, 30));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 10, 16, 15));
    }

    @Test
    void parsesDayAfterTomorrowWithEntreEt() {
        ParsedChatQuery query = parseRoom("salles libres après-demain entre 8h et 10h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 12, 8, 0));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 12, 10, 0));
    }

    @Test
    void parsesDayAfterTomorrowAlias() {
        ParsedChatQuery query = parseRoom("salles libres surlendemain de 8h à 10h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.dateReference()).isNull();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 12, 8, 0));
    }

    @Test
    void parsesIsoDateAndColonTimes() {
        ParsedChatQuery query = parseRoom("salles libres le 2026-03-20 de 10:00 à 11:30");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 20, 10, 0));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 20, 11, 30));
    }

    @Test
    void parsesSlashDate() {
        ParsedChatQuery query = parseRoom("salles libres le 15/03/2026 de 10h à 12h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 15, 10, 0));
    }

    @Test
    void parsesFrenchWeekdaysAndNextWeekday() {
        ParsedChatQuery mercredi = parseRoom("salles libres mercredi de 10h à 12h");
        assertThat(mercredi.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 10, 0));

        ParsedChatQuery lundiProchain = parseRoom("salles libres lundi prochain de 10h à 12h");
        assertThat(lundiProchain.debut()).isEqualTo(LocalDateTime.of(2026, 3, 16, 10, 0));
    }

    @Test
    void parsesPlainHourRangeWithDeEt() {
        ParsedChatQuery query = parseRoom("salles libres demain de 10 à 12");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 10, 0));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 11, 12, 0));
    }

    @Test
    void allowsExactlyTwelveHours() {
        ParsedChatQuery query = parseRoom("salles libres demain de 8h à 20h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 8, 0));
        assertThat(query.fin()).isEqualTo(LocalDateTime.of(2026, 3, 11, 20, 0));
    }

    @Test
    void clarifiesMissingDate() {
        ParsedChatQuery query = parseRoom("salles libres de 10h à 12h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Précisez la date");
    }

    @Test
    void clarifiesMissingTimes() {
        ParsedChatQuery query = parseRoom("salles libres demain");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Précisez les heures");
    }

    @Test
    void clarifiesMissingEndTime() {
        ParsedChatQuery query = parseRoom("salles libres demain de 10h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("heure de fin");
    }

    @Test
    void clarifiesMissingDateAndTimes() {
        ParsedChatQuery query = parseRoom("Quelles salles sont libres ?");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("date", "heures");
    }

    @Test
    void rejectsEndBeforeStart() {
        ParsedChatQuery query = parseRoom("salles libres demain de 14h à 10h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("après l'heure de début");
    }

    @Test
    void rejectsRangesLongerThanTwelveHours() {
        ParsedChatQuery query = parseRoom("salles libres demain de 8h à 21h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("12 heures");
    }

    @Test
    void rejectsPastAndTooFarDates() {
        ParsedChatQuery past = parseRoom("salles libres le 2026-03-09 de 10h à 12h");
        assertThat(past.hasClarification()).isTrue();
        assertThat(past.clarification()).contains("aujourd'hui ou dans le futur");

        ParsedChatQuery tooFar = parseRoom("salles libres le 2027-04-01 de 10h à 12h");
        assertThat(tooFar.hasClarification()).isTrue();
        assertThat(tooFar.clarification()).contains("trop lointaine");

        ParsedChatQuery pastToday = parseRoom("salles libres aujourd'hui de 8h à 9h");
        assertThat(pastToday.hasClarification()).isTrue();
        assertThat(pastToday.clarification()).contains("dans le passé");
    }

    @Test
    void rejectsInvalidCalendarDates() {
        ParsedChatQuery query = parseRoom("salles libres le 31/02/2026 de 10h à 12h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Date invalide");
    }

    @Test
    void rejectsInvalidTimes() {
        ParsedChatQuery query = parseRoom("salles libres demain de 25h à 26h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Heure invalide");
    }

    @Test
    void clarifiesMultipleDatesAndTimes() {
        ParsedChatQuery dates = parseRoom("salles libres demain ou après-demain de 10h à 12h");
        assertThat(dates.hasClarification()).isTrue();
        assertThat(dates.clarification()).contains("Plusieurs dates");

        ParsedChatQuery times = parseRoom("salles libres demain de 8h à 10h puis de 14h à 16h");
        assertThat(times.hasClarification()).isTrue();
        assertThat(times.clarification()).contains("Plusieurs heures");
    }

    @Test
    void parsesRoomFiltersAndDoesNotTreatCapacityAsTimeRange() {
        ParsedChatQuery query = parseRoom(
                "salles de cours du département Électrique pour au moins 40 personnes demain de 10h à 12h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.roomType()).isEqualTo(TypeSalle.SALLE_COURS);
        assertThat(query.departementHint()).isEqualTo("electrique");
        assertThat(query.capaciteMin()).isEqualTo(40);
        assertThat(query.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 10, 0));

        ParsedChatQuery capacityOnly = parseRoom(
                "salles pour 40 personnes demain de 10 à 12");
        assertThat(capacityOnly.hasClarification()).isFalse();
        assertThat(capacityOnly.capaciteMin()).isEqualTo(40);
        assertThat(capacityOnly.debut().toLocalTime().getHour()).isEqualTo(10);
    }

    @Test
    void parsesRoomCodeAndType() {
        ParsedChatQuery query = parseRoom("salle Info 2 libre demain de 10h à 12h");

        assertThat(query.hasClarification()).isFalse();
        assertThat(query.roomCodeHint()).isEqualTo("info 2");
        assertThat(query.roomType()).isEqualTo(TypeSalle.SALLE_INFO);
    }

    @Test
    void clarifiesMultipleRoomCodes() {
        ParsedChatQuery query = parseRoom("salles A1 et A2 libres demain de 10h à 12h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Plusieurs salles");
    }

    @Test
    void rejectsMultipleRoomTypesAndInvalidCapacity() {
        ParsedChatQuery types = parseRoom("salles de cours et amphi libres demain de 10h à 12h");
        assertThat(types.hasClarification()).isTrue();
        assertThat(types.clarification()).contains("un seul type de salle");

        ParsedChatQuery capacity = parseRoom("salles pour 0 personnes demain de 10h à 12h");
        assertThat(capacity.hasClarification()).isTrue();
        assertThat(capacity.clarification()).contains("capacité");
    }

    @Test
    void parsesEquipmentNamesCodesAndCategories() {
        ParsedChatQuery projector = parseEquipment("vidéoprojecteur disponible demain de 10h à 12h");
        assertThat(projector.hasClarification()).isFalse();
        assertThat(projector.equipmentCategory()).isNull();
        assertThat(projector.equipmentSearch()).isEqualTo("projecteur");

        ParsedChatQuery category = parseEquipment(
                "équipements audiovisuels disponibles demain de 10h à 12h");
        assertThat(category.hasClarification()).isFalse();
        assertThat(category.equipmentCategory()).isEqualTo(CategorieEquipement.AUDIOVISUEL);
        assertThat(category.equipmentSearch()).isNull();

        ParsedChatQuery pluralCategory = parseEquipment(
                "équipements informatiques disponibles demain de 10h à 12h");
        assertThat(pluralCategory.hasClarification()).isFalse();
        assertThat(pluralCategory.equipmentCategory()).isEqualTo(CategorieEquipement.INFORMATIQUE);

        ParsedChatQuery otherCategory = parseEquipment(
                "équipements autres disponibles demain de 10h à 12h");
        assertThat(otherCategory.hasClarification()).isFalse();
        assertThat(otherCategory.equipmentCategory()).isEqualTo(CategorieEquipement.AUTRE);

        ParsedChatQuery code = parseEquipment("PC-01 disponible demain de 10h à 12h");
        assertThat(code.hasClarification()).isFalse();
        assertThat(code.equipmentSearch()).isEqualTo("pc-01");
    }

    @Test
    void rejectsMultipleEquipmentFilters() {
        ParsedChatQuery query = parseEquipment(
                "data show et micro disponibles demain de 10h à 12h");

        assertThat(query.hasClarification()).isTrue();
        assertThat(query.clarification()).contains("Plusieurs équipements");
    }

    @Test
    void parsesTimetableReferenceDate() {
        ParsedChatQuery tomorrow = parser.parse("Mon emploi du temps de demain", ChatIntent.MY_TIMETABLE);
        assertThat(tomorrow.hasClarification()).isFalse();
        assertThat(tomorrow.dateReference()).isEqualTo(LocalDate.of(2026, 3, 11));

        ParsedChatQuery nextWeek = parser.parse(
                "Mon emploi du temps de la semaine prochaine", ChatIntent.MY_TIMETABLE);
        assertThat(nextWeek.hasClarification()).isFalse();
        assertThat(nextWeek.dateReference()).isEqualTo(LocalDate.of(2026, 3, 17));

        ParsedChatQuery defaultToday = parser.parse("Mon emploi du temps", ChatIntent.MY_TIMETABLE);
        assertThat(defaultToday.hasClarification()).isFalse();
        assertThat(defaultToday.dateReference()).isNull();
    }

    private ParsedChatQuery parseRoom(String message) {
        return parser.parse(message, ChatIntent.ROOM_AVAILABILITY);
    }

    private ParsedChatQuery parseEquipment(String message) {
        return parser.parse(message, ChatIntent.EQUIPMENT_AVAILABILITY);
    }
}
