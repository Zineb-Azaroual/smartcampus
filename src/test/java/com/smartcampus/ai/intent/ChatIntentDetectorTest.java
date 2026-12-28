package com.smartcampus.ai.intent;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChatIntentDetectorTest {

    private final ChatIntentDetector detector = new ChatIntentDetector();

    @Test
    void detectsNextCourseVariants() {
        assertThat(detector.detect("Quand est mon prochain cours ?").intent())
                .isEqualTo(ChatIntent.NEXT_COURSE);
        assertThat(detector.detect("À quelle heure est le prochain cours de demain ?").intent())
                .isEqualTo(ChatIntent.NEXT_COURSE);
        assertThat(detector.detect("Quand ai-je cours cet après-midi ?").intent())
                .isEqualTo(ChatIntent.NEXT_COURSE);
        assertThat(detector.detect("Cours suivant").intent())
                .isEqualTo(ChatIntent.NEXT_COURSE);
    }

    @Test
    void detectsTimetableVariants() {
        assertThat(detector.detect("Mon emploi du temps de la semaine prochaine").intent())
                .isEqualTo(ChatIntent.MY_TIMETABLE);
        assertThat(detector.detect("Affiche mon planning").intent())
                .isEqualTo(ChatIntent.MY_TIMETABLE);
        assertThat(detector.detect("Quels sont mes cours de la semaine ?").intent())
                .isEqualTo(ChatIntent.MY_TIMETABLE);
    }

    @Test
    void detectsMyReservationsVariants() {
        assertThat(detector.detect("Quelles sont mes réservations ?").intent())
                .isEqualTo(ChatIntent.MY_RESERVATIONS);
        assertThat(detector.detect("Est-ce que j'ai des demandes en cours ?").intent())
                .isEqualTo(ChatIntent.MY_RESERVATIONS);
        assertThat(detector.detect("Affiche mes resas").intent())
                .isEqualTo(ChatIntent.MY_RESERVATIONS);
    }

    @Test
    void detectsRoomAvailabilityVariants() {
        assertThat(detector.detect("Quelles salles sont libres demain de 10h à 12h ?").intent())
                .isEqualTo(ChatIntent.ROOM_AVAILABILITY);
        assertThat(detector.detect("La salle A2 est-elle occupée demain à 14h ?").intent())
                .isEqualTo(ChatIntent.ROOM_AVAILABILITY);
        assertThat(detector.detect("Je cherche une salle de cours pour 40 personnes demain").intent())
                .isEqualTo(ChatIntent.ROOM_AVAILABILITY);
        assertThat(detector.detect("Amphi 1 est-il libre le 2026-04-02 de 8h à 10h ?").intent())
                .isEqualTo(ChatIntent.ROOM_AVAILABILITY);
    }

    @Test
    void detectsEquipmentAvailabilityVariants() {
        assertThat(detector.detect("Quels vidéoprojecteurs sont disponibles demain de 10h à 12h ?").intent())
                .isEqualTo(ChatIntent.EQUIPMENT_AVAILABILITY);
        assertThat(detector.detect("Le matériel audiovisuel est-il disponible lundi de 8h30 à 10h15 ?").intent())
                .isEqualTo(ChatIntent.EQUIPMENT_AVAILABILITY);
        assertThat(detector.detect("DS-01 est-il libre demain de 9h à 11h ?").intent())
                .isEqualTo(ChatIntent.EQUIPMENT_AVAILABILITY);
        assertThat(detector.detect("Quels équipements sont libres demain de 10h à 12h ?").intent())
                .isEqualTo(ChatIntent.EQUIPMENT_AVAILABILITY);
    }

    @Test
    void keepsGeneralChatAndHowToQuestionsOutOfCampusDataRouting() {
        assertThat(detector.detect("Bonjour, comment vas-tu ?").intent())
                .isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(detector.detect("Comment réserver une salle ?").intent())
                .isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(detector.detect("Comment annuler ma réservation ?").intent())
                .isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(detector.detect("Quelle est la capacité de la salle A1 ?").intent())
                .isEqualTo(ChatIntent.GENERAL_CHAT);
    }

    @Test
    void appliesExplicitPrecedences() {
        IntentDetectionResult nextCourse = detector.detect("Mon prochain cours et mon emploi du temps");
        assertThat(nextCourse.ambiguous()).isFalse();
        assertThat(nextCourse.intent()).isEqualTo(ChatIntent.NEXT_COURSE);

        IntentDetectionResult reservations = detector.detect(
                "Mes réservations de salles libres demain de 10h à 12h");
        assertThat(reservations.ambiguous()).isFalse();
        assertThat(reservations.intent()).isEqualTo(ChatIntent.MY_RESERVATIONS);
    }

    @Test
    void flagsGenuineRoomAndEquipmentAmbiguity() {
        IntentDetectionResult result = detector.detect(
                "Une salle avec un data show est-elle libre demain de 10h à 12h ?");

        assertThat(result.ambiguous()).isTrue();
        assertThat(result.intent()).isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(result.candidates()).containsExactlyInAnyOrder(
                ChatIntent.EQUIPMENT_AVAILABILITY, ChatIntent.ROOM_AVAILABILITY);
    }

    @Test
    void handlesNullAndBlankMessagesAsGeneralChat() {
        assertThat(detector.detect(null).intent()).isEqualTo(ChatIntent.GENERAL_CHAT);
        assertThat(detector.detect("   ").intent()).isEqualTo(ChatIntent.GENERAL_CHAT);
    }
}
