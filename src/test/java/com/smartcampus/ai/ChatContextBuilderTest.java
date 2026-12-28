package com.smartcampus.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.smartcampus.ai.AiContextDtos.ChatContext;
import com.smartcampus.ai.AiContextDtos.EquipmentAvailabilityData;
import com.smartcampus.ai.AiContextDtos.MyReservationsData;
import com.smartcampus.ai.AiContextDtos.NextCourseData;
import com.smartcampus.ai.AiContextDtos.RoomAvailabilityData;
import com.smartcampus.ai.AiContextDtos.TimetableData;
import com.smartcampus.ai.intent.ChatIntent;
import com.smartcampus.ai.intent.ChatQueryParser;
import com.smartcampus.ai.intent.ParsedChatQuery;
import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.equipement.CategorieEquipement;
import com.smartcampus.equipement.EquipementDtos.EquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementDto;
import com.smartcampus.equipement.EquipementService;
import com.smartcampus.reservation.ReservationDtos.EmploiDuTempsDto;
import com.smartcampus.reservation.ReservationDtos.ReservationDto;
import com.smartcampus.reservation.ReservationService;
import com.smartcampus.reservation.StatutReservation;
import com.smartcampus.reservation.TypeReservation;
import com.smartcampus.room.RoomDtos.DepartementDto;
import com.smartcampus.room.RoomDtos.SalleDto;
import com.smartcampus.room.RoomService;
import com.smartcampus.room.TypeSalle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatContextBuilderTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-10T09:00:00Z"), ZoneOffset.UTC);

    private final CurrentUser student = new CurrentUser(
            10L, "etudiant@smartcampus.ma", "Sara", "El Fassi", Role.STUDENT, "INFO-2");
    private final CurrentUser admin = new CurrentUser(
            1L, "admin@smartcampus.ma", "Admin", "Campus", Role.ADMIN, null);

    @Mock
    private ReservationService reservations;
    @Mock
    private RoomService rooms;
    @Mock
    private EquipementService equipements;

    private ChatContextBuilder builder;
    private ChatQueryParser parser;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        builder = new ChatContextBuilder(reservations, rooms, equipements, CLOCK);
        parser = new ChatQueryParser(CLOCK);
        objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Test
    void nextCourseBuildsMinimalContextWithoutPrivateFields() throws Exception {
        ReservationDto reservation = reservation(
                "A1", LocalDateTime.of(2026, 3, 11, 10, 0), LocalDateTime.of(2026, 3, 11, 12, 0));
        when(reservations.prochainCours(student)).thenReturn(Optional.of(reservation));

        ChatContextResult result = builder.nextCourse(student);

        assertThat(result.hasDirectReply()).isFalse();
        ChatContext context = result.context();
        assertThat(context.intent()).isEqualTo(ChatIntent.NEXT_COURSE.name());
        assertThat(context.generatedAt()).isEqualTo(LocalDateTime.of(2026, 3, 10, 9, 0));
        NextCourseData data = (NextCourseData) context.data();
        assertThat(data.salleCode()).isEqualTo("A1");
        assertThat(data.debut()).isEqualTo(LocalDateTime.of(2026, 3, 11, 10, 0));
        assertThat(data.fin()).isEqualTo(LocalDateTime.of(2026, 3, 11, 12, 0));
        assertThat(data.type()).isEqualTo("COURS");
        assertThat(data.statut()).isEqualTo("CONFIRMEE");
        assertThat(data.groupe()).isEqualTo("INFO-2");

        String json = objectMapper.writeValueAsString(context);
        assertThat(json).contains("A1", "INFO-2");
        assertNoPrivateFields(json);
        assertThat(json).doesNotContain("Motif confidentiel", "Sara El Fassi", "Raison privée");
        verify(reservations).prochainCours(student);
        verifyNoInteractions(rooms, equipements);
    }

    @Test
    void nextCourseForAdminIsDirectReplyWithoutQueryingData() {
        ChatContextResult result = builder.nextCourse(admin);

        assertThat(result.context()).isNull();
        assertThat(result.hasDirectReply()).isTrue();
        assertThat(result.directReply()).contains("administrateur");
        verifyNoInteractions(reservations, rooms, equipements);
    }

    @Test
    void nextCourseWithoutResultIsHonestDirectReply() {
        when(reservations.prochainCours(student)).thenReturn(Optional.empty());

        ChatContextResult result = builder.nextCourse(student);

        assertThat(result.hasDirectReply()).isTrue();
        assertThat(result.directReply()).contains("Aucun prochain cours");
    }

    @Test
    void myReservationsForAdminStillUsesOwnReservationsOnly() throws Exception {
        ReservationDto roomReservation = reservation(
                "B2", LocalDateTime.of(2026, 3, 12, 14, 0), LocalDateTime.of(2026, 3, 12, 16, 0));
        ReservationEquipementDto equipmentReservation = new ReservationEquipementDto(
                501L, 7L, "DS-01", "Data Show", CategorieEquipement.AUDIOVISUEL, 2,
                LocalDateTime.of(2026, 3, 13, 9, 0), LocalDateTime.of(2026, 3, 13, 11, 0),
                "Motif équipement privé", StatutReservation.EN_ATTENTE,
                null, null, 1L, "Admin Campus", LocalDateTime.of(2026, 3, 1, 8, 0));
        when(reservations.mesReservations(admin)).thenReturn(List.of(roomReservation));
        when(equipements.mesReservations(admin)).thenReturn(List.of(equipmentReservation));

        ChatContextResult result = builder.myReservations(admin);

        MyReservationsData data = (MyReservationsData) result.context().data();
        assertThat(data.reservationsSalle()).hasSize(1);
        assertThat(data.reservationsSalle().get(0).salleCode()).isEqualTo("B2");
        assertThat(data.reservationsEquipement()).hasSize(1);
        assertThat(data.reservationsEquipement().get(0).equipementCode()).isEqualTo("DS-01");
        assertThat(data.reservationsEquipement().get(0).quantite()).isEqualTo(2);

        String json = objectMapper.writeValueAsString(result.context());
        assertNoPrivateFields(json);
        assertThat(json).doesNotContain("Motif confidentiel", "Motif équipement privé",
                "Sara El Fassi", "Admin Campus", "Raison privée");

        verify(reservations).mesReservations(admin);
        verify(equipements).mesReservations(admin);
        verify(reservations, never()).toutes(any(), any(), any(), any());
        verify(reservations, never()).demandesEnAttente(any());
        verify(equipements, never()).toutes(any(), any(), any(), any());
        verify(equipements, never()).demandesEnAttente(any());
    }

    @Test
    void roomAvailabilityAppliesFiltersAndOmitsPrivateFields() throws Exception {
        LocalDateTime debut = LocalDateTime.of(2026, 3, 11, 10, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 3, 11, 12, 0);
        SalleDto a1 = new SalleDto(77L, "A1", TypeSalle.SALLE_COURS, 40, 1L,
                "Électrique", true, 3);
        SalleDto a2 = new SalleDto(78L, "A2", TypeSalle.SALLE_COURS, 40, 1L,
                "Électrique", false, 1);
        when(rooms.salles(isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(List.of(a1, a2));
        when(rooms.departements()).thenReturn(List.of(new DepartementDto(1L, "Électrique")));
        when(rooms.salles(eq(TypeSalle.SALLE_COURS), eq(1L), eq(40), eq(debut), eq(fin)))
                .thenReturn(List.of(a1));

        ParsedChatQuery query = parser.parse(
                "salles de cours du département Électrique pour au moins 40 personnes "
                        + "demain de 10h à 12h",
                ChatIntent.ROOM_AVAILABILITY);
        ChatContextResult result = builder.roomAvailability(student, query);

        RoomAvailabilityData data = (RoomAvailabilityData) result.context().data();
        assertThat(data.debut()).isEqualTo(debut);
        assertThat(data.fin()).isEqualTo(fin);
        assertThat(data.typeFiltre()).isEqualTo("SALLE_COURS");
        assertThat(data.departementNom()).isEqualTo("Électrique");
        assertThat(data.capaciteMin()).isEqualTo(40);
        assertThat(data.salles()).hasSize(1);
        assertThat(data.salles().get(0).code()).isEqualTo("A1");
        assertThat(data.salles().get(0).disponible()).isTrue();

        String json = objectMapper.writeValueAsString(result.context());
        assertThat(json).contains("A1", "Électrique");
        assertNoPrivateFields(json);
        verify(rooms).salles(eq(TypeSalle.SALLE_COURS), eq(1L), eq(40), eq(debut), eq(fin));
    }

    @Test
    void roomAvailabilityUnknownCodeReturnsDirectReply() {
        when(rooms.salles(isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(List.of(new SalleDto(77L, "A1", TypeSalle.SALLE_COURS, 40, 1L,
                        "Électrique", true, 0)));

        ParsedChatQuery query = parser.parse(
                "salle Z9 libre demain de 10h à 12h", ChatIntent.ROOM_AVAILABILITY);
        ChatContextResult result = builder.roomAvailability(student, query);

        assertThat(result.hasDirectReply()).isTrue();
        assertThat(result.directReply()).containsIgnoringCase("z9");
        verify(rooms).salles(isNull(), isNull(), isNull(), isNull(), isNull());
        verifyNoMoreInteractions(rooms);
    }

    @Test
    void roomAvailabilityClarifiesUnknownDepartment() {
        when(rooms.salles(isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(List.of(new SalleDto(77L, "A1", TypeSalle.SALLE_COURS, 40, 1L,
                        "Électrique", true, 0)));
        when(rooms.departements()).thenReturn(List.of(new DepartementDto(1L, "Électrique")));

        ParsedChatQuery query = parser.parse(
                "salles du département Inconnu libres demain de 10h à 12h",
                ChatIntent.ROOM_AVAILABILITY);
        ChatContextResult result = builder.roomAvailability(student, query);

        assertThat(result.hasDirectReply()).isTrue();
        assertThat(result.directReply()).containsIgnoringCase("inconnu");
    }

    @Test
    void equipmentAvailabilityAlwaysPassesInclureInactifsFalseEvenForAdmin() throws Exception {
        LocalDateTime debut = LocalDateTime.of(2026, 3, 11, 10, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 3, 11, 12, 0);
        EquipementDto dataShow = new EquipementDto(9L, "DS-01", "Data Show",
                CategorieEquipement.AUDIOVISUEL, "Audiovisuel", 8,
                "Description privée inutile", true, 5, true, 4);
        when(equipements.lister(CategorieEquipement.AUDIOVISUEL, debut, fin, false))
                .thenReturn(List.of(dataShow));

        ParsedChatQuery query = parser.parse(
                "équipements audiovisuels disponibles demain de 10h à 12h",
                ChatIntent.EQUIPMENT_AVAILABILITY);
        ChatContextResult result = builder.equipmentAvailability(admin, query);

        EquipmentAvailabilityData data = (EquipmentAvailabilityData) result.context().data();
        assertThat(data.debut()).isEqualTo(debut);
        assertThat(data.fin()).isEqualTo(fin);
        assertThat(data.categorieFiltre()).isEqualTo("AUDIOVISUEL");
        assertThat(data.equipements()).hasSize(1);
        assertThat(data.equipements().get(0).code()).isEqualTo("DS-01");
        assertThat(data.equipements().get(0).quantiteTotale()).isEqualTo(8);
        assertThat(data.equipements().get(0).quantiteDisponible()).isEqualTo(5);
        assertThat(data.equipements().get(0).disponible()).isTrue();

        String json = objectMapper.writeValueAsString(result.context());
        assertThat(json).contains("DS-01", "Data Show");
        assertNoPrivateFields(json);
        assertThat(json).doesNotContain("Description privée inutile", "\"actif\":");
        verify(equipements).lister(CategorieEquipement.AUDIOVISUEL, debut, fin, false);
        verify(equipements, never()).lister(any(), any(), any(), eq(true));
    }

    @Test
    void equipmentSearchResolvesProjectorAliasAndFiltersResults() {
        LocalDateTime debut = LocalDateTime.of(2026, 3, 11, 10, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 3, 11, 12, 0);
        EquipementDto dataShow = new EquipementDto(9L, "DS-01", "Data Show",
                CategorieEquipement.AUDIOVISUEL, "Audiovisuel", 8,
                "Vidéoprojecteur portable", true, 5, true, 1);
        EquipementDto microphone = new EquipementDto(10L, "MIC-01", "Microphone sans fil",
                CategorieEquipement.AUDIOVISUEL, "Audiovisuel", 6,
                "Micro HF", true, 6, true, 0);
        when(equipements.lister(null, debut, fin, false))
                .thenReturn(List.of(microphone, dataShow));

        ParsedChatQuery query = parser.parse(
                "vidéoprojecteur disponible demain de 10h à 12h",
                ChatIntent.EQUIPMENT_AVAILABILITY);
        ChatContextResult result = builder.equipmentAvailability(student, query);

        EquipmentAvailabilityData data = (EquipmentAvailabilityData) result.context().data();
        assertThat(data.recherche()).isEqualTo("projecteur");
        assertThat(data.equipements()).extracting(AiContextDtos.EquipmentSummary::code)
                .containsExactly("DS-01");
    }

    @Test
    void equipmentSearchWithoutMatchIsDirectReply() {
        LocalDateTime debut = LocalDateTime.of(2026, 3, 11, 10, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 3, 11, 12, 0);
        when(equipements.lister(null, debut, fin, false)).thenReturn(List.of());

        ParsedChatQuery query = parser.parse(
                "vidéoprojecteur disponible demain de 10h à 12h",
                ChatIntent.EQUIPMENT_AVAILABILITY);
        ChatContextResult result = builder.equipmentAvailability(student, query);

        assertThat(result.hasDirectReply()).isTrue();
        assertThat(result.directReply()).contains("projecteur");
    }

    @Test
    void timetableUsesReservationServiceAndOmitsPrivateFields() throws Exception {
        LocalDate mardi = LocalDate.of(2026, 3, 11);
        ReservationDto entry = reservation(
                "C1", LocalDateTime.of(2026, 3, 11, 8, 0), LocalDateTime.of(2026, 3, 11, 10, 0));
        when(reservations.emploiDuTemps(student, mardi))
                .thenReturn(new EmploiDuTempsDto(LocalDate.of(2026, 3, 9), List.of(entry)));

        ParsedChatQuery query = parser.parse(
                "Mon emploi du temps de demain", ChatIntent.MY_TIMETABLE);
        ChatContextResult result = builder.timetable(student, query);

        TimetableData data = (TimetableData) result.context().data();
        assertThat(data.lundi()).isEqualTo(LocalDate.of(2026, 3, 9));
        assertThat(data.creneaux()).hasSize(1);
        assertThat(data.creneaux().get(0).salleCode()).isEqualTo("C1");

        String json = objectMapper.writeValueAsString(result.context());
        assertNoPrivateFields(json);
        assertThat(json).doesNotContain("Motif confidentiel", "Sara El Fassi", "Raison privée");
        verify(reservations).emploiDuTemps(student, mardi);
    }

    private static ReservationDto reservation(String salleCode, LocalDateTime debut, LocalDateTime fin) {
        return new ReservationDto(
                99L, 5L, salleCode, debut, fin, "Motif confidentiel",
                TypeReservation.COURS, StatutReservation.CONFIRMEE,
                "Raison privée", "Annulation privée", "INFO-2",
                42L, "Sara El Fassi", LocalDateTime.of(2026, 2, 1, 12, 0));
    }

    private static void assertNoPrivateFields(String json) {
        assertThat(json).doesNotContain(
                "\"id\":",
                "\"salleId\":",
                "\"equipementId\":",
                "\"departementId\":",
                "\"demandeurId\":",
                "\"demandeurNom\":",
                "\"motif\":",
                "\"raisonRefus\":",
                "\"raisonAnnulation\":",
                "\"creeLe\":",
                "\"description\":",
                "\"demandesEnAttente\":");
    }
}
