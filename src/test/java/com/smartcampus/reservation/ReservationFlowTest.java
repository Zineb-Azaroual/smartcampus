package com.smartcampus.reservation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours complets sur l'API réelle (H2, données de démonstration) :
 * règles RG2 à RG10, contrôle d'accès, et notifications produites par chaque action.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReservationFlowTest {

    static final String MDP = "Campus2026!";
    static final String ADMIN = "admin@smartcampus.ma";
    static final String PROF = "prof.bennani@smartcampus.ma";
    static final String PROF2 = "prof.idrissi@smartcampus.ma";
    static final String ETUDIANT = "etudiant@smartcampus.ma";      // groupe INFO-2
    static final String ETUDIANT2 = "etudiant2@smartcampus.ma";    // groupe INFO-2
    static final String ETUDIANT3 = "etudiant3@smartcampus.ma";    // groupe RESEAUX-1

    /** Chaque test travaille sur son propre jour, loin dans le futur, hors données de démo. */
    private static final AtomicInteger JOUR = new AtomicInteger();
    private static final Map<String, String> TOKENS = new ConcurrentHashMap<>();

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationService reservationService;

    // ------------------------------------------------------------------ création et RG7

    @Test
    void professeurReserveConfirmeToutDeSuiteEtEstNotifie() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        JsonNode r = reserver(PROF, salle("C3"), debut, debut.plusHours(2), "EVENEMENT", "Réunion", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"))
                .andReturn().getResponse().getContentAsString().transform(this::lire);

        assertThat(notification(PROF, "CONFIRMATION_RESERVATION", r.get("id").asLong()))
                .as("le professeur reçoit une confirmation")
                .isNotNull();
        assertThat(notification(PROF, "CONFIRMATION_RESERVATION", r.get("id").asLong()).get("message").asText())
                .contains("C3");
    }

    @Test
    void deuxReservationsConfirmeesNePeuventPasSeChevaucher() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long c3 = salle("C3");
        reserver(PROF, c3, debut, debut.plusHours(2), "EVENEMENT", "Réunion", null).andExpect(status().isCreated());

        reserver(PROF2, c3, debut.plusHours(1), debut.plusHours(3), "EVENEMENT", "Autre", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("La salle C3 est déjà réservée sur ce créneau."));
        // Créneau collé (commence à la fin du précédent) : accepté
        reserver(PROF2, c3, debut.plusHours(2), debut.plusHours(3), "EVENEMENT", "Autre", null)
                .andExpect(status().isCreated());
        // Une autre salle au même moment : acceptée
        reserver(PROF2, salle("E1"), debut, debut.plusHours(2), "EVENEMENT", "Autre", null)
                .andExpect(status().isCreated());
    }

    @Test
    void reglesDeCreation() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long e1 = salle("E1");
        // RG2 : un étudiant ne réserve que pour un événement
        reserver(ETUDIANT, e1, debut, debut.plusHours(1), "COURS", "Révision", null)
                .andExpect(status().isBadRequest());
        // RG8 : la fin est après le début
        reserver(PROF, e1, debut, debut, "EVENEMENT", "Réunion", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("La fin doit être après le début."));
        // Créneau passé
        reserver(PROF, e1, LocalDateTime.now().minusDays(1), LocalDateTime.now().minusDays(1).plusHours(1),
                "EVENEMENT", "Réunion", null)
                .andExpect(status().isBadRequest());
        // Un cours sans groupe ne pourrait apparaître dans aucun emploi du temps
        reserver(PROF, e1, debut, debut.plusHours(1), "COURS", "Cours", null)
                .andExpect(status().isBadRequest());
        // L'administrateur valide, il ne réserve pas
        reserver(ADMIN, e1, debut, debut.plusHours(1), "EVENEMENT", "Réunion", null)
                .andExpect(status().isForbidden());
        // Champ manquant : message lisible, pas de trace technique
        mvc.perform(post("/api/reservations").header("Authorization", bearer(PROF))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"salleId\":" + e1 + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void occupationDeToutesLesSallesEnUnSeulAppel() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long c1 = salle("C1");
        long e2 = salle("E2");
        reserver(PROF, c1, debut, debut.plusHours(2), "EVENEMENT", "Jury confidentiel", null).andExpect(status().isCreated());
        reserver(ETUDIANT, e2, debut, debut.plusHours(1), "EVENEMENT", "Club", null).andExpect(status().isCreated());

        String corps = mvc.perform(get("/api/salles/occupations").param("jour", debut.toLocalDate().toString())
                        .header("Authorization", bearer(ETUDIANT3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['" + c1 + "'].length()").value(1))
                .andExpect(jsonPath("$['" + c1 + "'][0].statut").value("CONFIRMEE"))
                .andExpect(jsonPath("$['" + e2 + "'][0].statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$['" + salle("C2") + "']").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        // Ni le motif ni le demandeur ne sont visibles des autres
        assertThat(corps).doesNotContain("Jury").doesNotContain("Club").doesNotContain("@");

        mvc.perform(get("/api/salles/occupations").param("jour", debut.toLocalDate().toString()))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ demande étudiant (RG5)

    @Test
    void demandeEtudiantEnAttentePuisValideeParAdmin() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(14, 0);
        long id = id(reserver(ETUDIANT, salle("Amphi 2"), debut, debut.plusHours(2), "EVENEMENT", "Hackathon", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")));

        assertThat(notification(ADMIN, "NOUVELLE_DEMANDE", id)).as("l'administrateur est prévenu").isNotNull();
        assertThat(contientId(get("/api/reservations/en-attente"), ADMIN, id)).isTrue();

        mvc.perform(post("/api/reservations/" + id + "/validation").header("Authorization", bearer(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"));
        assertThat(notification(ETUDIANT, "CONFIRMATION_RESERVATION", id)).isNotNull();

        // Déjà traitée
        mvc.perform(post("/api/reservations/" + id + "/validation").header("Authorization", bearer(ADMIN)))
                .andExpect(status().isConflict());
    }

    @Test
    void validerUneDemandeRefuseLesDemandesConcurrentes() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(14, 0);
        long amphi = salle("Amphi 2");
        long a = id(reserver(ETUDIANT, amphi, debut, debut.plusHours(2), "EVENEMENT", "Club", null)
                .andExpect(status().isCreated()));
        long b = id(reserver(ETUDIANT3, amphi, debut.plusHours(1), debut.plusHours(3), "EVENEMENT", "BDE", null)
                .andExpect(status().isCreated()));
        JsonNode salles = lire(mvc.perform(get("/api/salles").param("debut", debut.toString())
                        .param("fin", debut.plusHours(2).toString()).header("Authorization", bearer(ETUDIANT2)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode s : salles) {
            if (s.get("id").asLong() == amphi) {
                assertThat(s.get("disponible").asBoolean()).isTrue();
                assertThat(s.get("demandesEnAttente").asInt()).isEqualTo(2);
            }
        }

        mvc.perform(post("/api/reservations/" + a + "/validation").header("Authorization", bearer(ADMIN)))
                .andExpect(status().isOk());

        assertThat(contientId(get("/api/reservations/en-attente"), ADMIN, b)).isFalse();
        assertThat(notification(ETUDIANT3, "REFUS_DEMANDE", b).get("message").asText())
                .contains("attribuée à une autre réservation");
        mvc.perform(post("/api/reservations/" + b + "/validation").header("Authorization", bearer(ADMIN)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Cette demande a déjà été traitée."));
    }

    @Test
    void unProfesseurQuiReserveRefuseLesDemandesEnAttente() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long b1 = salle("B1");
        long demande = id(reserver(ETUDIANT, b1, debut, debut.plusHours(1), "EVENEMENT", "Club", null)
                .andExpect(status().isCreated()));

        reserver(PROF, b1, debut, debut.plusHours(2), "COURS", "Cours : Réseaux", "RESEAUX-1")
                .andExpect(status().isCreated());

        assertThat(notification(ETUDIANT, "REFUS_DEMANDE", demande)).isNotNull();
        assertThat(contientId(get("/api/reservations/en-attente"), ADMIN, demande)).isFalse();
    }

    @Test
    void personneNeReserveDeuxFoisLeMemeCreneau() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        reserver(ETUDIANT2, salle("C3"), debut, debut.plusHours(1), "EVENEMENT", "Club", null)
                .andExpect(status().isCreated());
        reserver(ETUDIANT2, salle("C3"), debut, debut.plusHours(1), "EVENEMENT", "Club", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.startsWith(
                        "Vous avez déjà une demande en attente sur ce créneau : C3")));
        reserver(PROF2, salle("A1"), debut, debut.plusHours(2), "EVENEMENT", "Réunion", null)
                .andExpect(status().isCreated());
        reserver(PROF2, salle("A2"), debut.plusHours(1), debut.plusHours(3), "EVENEMENT", "Réunion", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.startsWith(
                        "Vous avez déjà une réservation sur ce créneau : A1")));
    }

    @Test
    void reservationsSimultaneesSurLaMemeSalle() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(16, 0);
        long amphi = salle("Amphithéâtre");
        String[] profs = {PROF, PROF2, "prof.amrani@smartcampus.ma", "prof.alaoui@smartcampus.ma",
                "prof.berrada@smartcampus.ma", "prof.sebti@smartcampus.ma", "prof.ouazzani@smartcampus.ma",
                "prof.elmansouri@smartcampus.ma"};
        for (String p : profs) {
            bearer(p);
        }

        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(profs.length);
        java.util.concurrent.CountDownLatch depart = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Integer>> resultats = new java.util.ArrayList<>();
        for (String p : profs) {
            resultats.add(pool.submit(() -> {
                depart.await();
                return reserver(p, amphi, debut, debut.plusHours(2), "EVENEMENT", "Conférence", null)
                        .andReturn().getResponse().getStatus();
            }));
        }
        depart.countDown();
        java.util.List<Integer> codes = new java.util.ArrayList<>();
        for (java.util.concurrent.Future<Integer> f : resultats) {
            codes.add(f.get(30, java.util.concurrent.TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(codes).containsOnly(201, 409);
        assertThat(codes.stream().filter(c -> c == 201).count()).isEqualTo(1);
    }

    @Test
    void refusAvecRaisonEnvoyeeAEtudiant() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(14, 0);
        long id = id(reserver(ETUDIANT, salle("B3"), debut, debut.plusHours(1), "EVENEMENT", "Réunion", null));

        mvc.perform(post("/api/reservations/" + id + "/refus").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations/" + id + "/refus").header("Authorization", bearer(ETUDIANT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\"moi-même\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/reservations/" + id + "/refus").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\"Salle réservée pour un examen.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSEE"));

        assertThat(notification(ETUDIANT, "REFUS_DEMANDE", id).get("message").asText())
                .contains("Salle réservée pour un examen.");
    }

    // ------------------------------------------------------------------ annulation (RG9) et contrôle d'accès

    @Test
    void annulationParAdminPrevientLeProfEtLesEtudiantsDuGroupe() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(8, 30);
        long id = id(reserver(PROF, salle("C2"), debut, debut.plusHours(2), "COURS", "Cours : Java", "INFO-2")
                .andExpect(status().isCreated()));

        // Un étudiant ne peut pas annuler la réservation d'un autre : 404, comme si elle n'existait pas
        annuler(ETUDIANT, id, "test").andExpect(status().isNotFound());
        // L'administrateur doit donner une raison
        annuler(ADMIN, id, null).andExpect(status().isBadRequest());
        annuler(ADMIN, id, "Coupure d'électricité")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"));

        assertThat(notification(PROF, "ANNULATION_RESERVATION", id).get("message").asText())
                .contains("Coupure d'électricité");
        assertThat(notification(ETUDIANT, "ANNULATION_RESERVATION", id)).as("étudiant du groupe INFO-2").isNotNull();
        assertThat(notification(ETUDIANT2, "ANNULATION_RESERVATION", id)).as("étudiant du groupe INFO-2").isNotNull();
        assertThat(notification(ETUDIANT3, "ANNULATION_RESERVATION", id)).as("autre groupe").isNull();

        annuler(ADMIN, id, "encore").andExpect(status().isConflict());
    }

    @Test
    void chacunAnnuleLaSienneSansSeNotifierLuiMeme() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(16, 0);
        long id = id(reserver(ETUDIANT, salle("B3"), debut, debut.plusHours(1), "EVENEMENT", "Club", null));
        annuler(ETUDIANT, id, null).andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("ANNULEE"));
        assertThat(notification(ETUDIANT, "ANNULATION_RESERVATION", id)).isNull();
    }

    @Test
    void controleDAcces() throws Exception {
        mvc.perform(get("/api/salles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/salles").header("Authorization", "Bearer faux-jeton")).andExpect(status().isUnauthorized());
        for (String route : new String[]{"/api/reservations/en-attente", "/api/dashboard", "/api/utilisateurs",
                "/api/reservations?du=2030-01-01&au=2030-01-02"}) {
            mvc.perform(get(route).header("Authorization", bearer(ETUDIANT))).andExpect(status().isForbidden());
            mvc.perform(get(route).header("Authorization", bearer(PROF))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/salles").header("Authorization", bearer(PROF))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"X1\",\"type\":\"SALLE_COURS\",\"capacite\":10,\"departementId\":1}"))
                .andExpect(status().isForbidden());

        // Une notification d'un autre utilisateur ne peut pas être marquée lue
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long id = id(reserver(PROF, salle("E2"), debut, debut.plusHours(1), "EVENEMENT", "Réunion", null));
        long notif = notification(PROF, "CONFIRMATION_RESERVATION", id).get("id").asLong();
        mvc.perform(post("/api/notifications/" + notif + "/lu").header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/notifications/" + notif + "/lu").header("Authorization", bearer(PROF)))
                .andExpect(status().isNoContent());
        assertThat(notification(PROF, "CONFIRMATION_RESERVATION", id).get("lu").asBoolean()).isTrue();

        // Les anciennes routes qui lisaient ou envoyaient les notifications de n'importe qui ont disparu
        mvc.perform(get("/api/notifications/user/1").header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/api/notifications/test-send/1").header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().is4xxClientError());
    }

    // ------------------------------------------------------------------ alerte « salle libérée » (NT-05)

    @Test
    void alerteDeDisponibilite() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long e2 = salle("E2");
        long id = id(reserver(PROF, e2, debut, debut.plusHours(2), "EVENEMENT", "Réunion", null));

        // Salle libre sur ce créneau : pas d'alerte, on peut réserver directement
        alerte(ETUDIANT, e2, debut.plusHours(3), debut.plusHours(4)).andExpect(status().isConflict());
        long alerte = id(alerte(ETUDIANT, e2, debut, debut.plusHours(1)).andExpect(status().isCreated()));

        annuler(PROF, id, null).andExpect(status().isOk());

        assertThat(notificationParType(ETUDIANT, "SALLE_DISPONIBLE", "E2")).isNotNull();
        assertThat(contientId(get("/api/alertes/mes"), ETUDIANT, alerte)).as("alerte consommée").isFalse();
        mvc.perform(delete("/api/alertes/" + alerte).header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ changement de salle (NT-04)

    @Test
    void changementDeSalle() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long id = id(reserver(PROF, salle("A2"), debut, debut.plusHours(2), "COURS", "Cours : Automatique", "ELEC-1"));
        reserver(PROF2, salle("A3"), debut, debut.plusHours(1), "EVENEMENT", "Réunion", null);

        changerSalle(ADMIN, id, salle("A3")).andExpect(status().isConflict());
        changerSalle(ETUDIANT, id, salle("A1")).andExpect(status().isNotFound());
        changerSalle(ADMIN, id, salle("A1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salleCode").value("A1"));

        assertThat(notification(PROF, "CHANGEMENT_SALLE", id).get("message").asText()).contains("A2").contains("A1");
    }

    // ------------------------------------------------------------------ emploi du temps

    @Test
    void emploiDuTempsParGroupe() throws Exception {
        LocalDate jour = nouveauJour();
        LocalDateTime debut = jour.atTime(8, 30);
        long id = id(reserver(PROF, salle("C1"), debut, debut.plusHours(2), "COURS", "Cours : Algorithmique", "INFO-2"));
        LocalDate lundi = jour.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        assertThat(contientId(get("/api/emploi-du-temps?semaine=" + jour), ETUDIANT, id, "creneaux")).isTrue();
        assertThat(contientId(get("/api/emploi-du-temps?semaine=" + jour), ETUDIANT3, id, "creneaux")).isFalse();
        assertThat(contientId(get("/api/emploi-du-temps?semaine=" + jour), PROF, id, "creneaux")).isTrue();
        mvc.perform(get("/api/emploi-du-temps?semaine=" + jour).header("Authorization", bearer(ETUDIANT)))
                .andExpect(jsonPath("$.lundi").value(lundi.toString()));
    }

    // ------------------------------------------------------------------ rappel (NT-02)

    @Test
    void rappelEnvoyeUneSeuleFois() throws Exception {
        long salle = id(mvc.perform(post("/api/salles").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"Test Rappel\",\"type\":\"AMPHI\",\"capacite\":20}"))
                .andExpect(status().isCreated()));
        LocalDateTime debut = LocalDateTime.now().plusMinutes(20).withSecond(0).withNano(0);
        long id = id(reserver(PROF2, salle, debut, debut.plusHours(1), "EVENEMENT", "Réunion", null)
                .andExpect(status().isCreated()));

        assertThat(reservationService.envoyerRappels()).isGreaterThanOrEqualTo(1);
        reservationService.envoyerRappels();

        JsonNode liste = lire(mvc.perform(get("/api/notifications/me").header("Authorization", bearer(PROF2)))
                .andReturn().getResponse().getContentAsString());
        long rappels = StreamSupport.stream(liste.spliterator(), false)
                .filter(n -> n.get("type").asText().equals("RAPPEL_RESERVATION") && n.get("reservationId").asLong() == id)
                .count();
        assertThat(rappels).isEqualTo(1);
    }

    // ------------------------------------------------------------------ salles (RG10)

    @Test
    void gestionDesSalles() throws Exception {
        String admin = bearer(ADMIN);
        mvc.perform(post("/api/salles").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"Amphi X\",\"type\":\"AMPHI\",\"capacite\":100,\"departementId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Un amphi n'appartient à aucun département."));
        mvc.perform(post("/api/salles").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"c1\",\"type\":\"SALLE_COURS\",\"capacite\":30,\"departementId\":1}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/salles?type=AMPHI&capaciteMin=200").header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("Amphithéâtre"));

        // Disponibilité sur un créneau
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        reserver(PROF, salle("B2"), debut, debut.plusHours(2), "EVENEMENT", "Réunion", null);
        JsonNode liste = lire(mvc.perform(get("/api/salles").param("debut", debut.toString())
                        .param("fin", debut.plusHours(1).toString()).header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode s : liste) {
            if (s.get("code").asText().equals("B2")) {
                assertThat(s.get("disponible").asBoolean()).isFalse();
            }
            if (s.get("code").asText().equals("B1")) {
                assertThat(s.get("disponible").asBoolean()).isTrue();
            }
        }
    }

    // ------------------------------------------------------------------ tableau de bord

    @Test
    void tableauDeBordCalculeLeTauxSurLesHeuresDOuverture() throws Exception {
        String admin = bearer(ADMIN);
        long dep = id(mvc.perform(post("/api/departements").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Département test tableau\"}"))
                .andExpect(status().isCreated()));
        long salle = id(mvc.perform(post("/api/salles").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"T1\",\"type\":\"SALLE_COURS\",\"capacite\":20,\"departementId\":" + dep + "}"))
                .andExpect(status().isCreated()));

        LocalDate lundi = LocalDate.now().plusYears(3).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        // 07:00 → 13:00 : 5 h comptées dans les heures d'ouverture (08:00 → 18:00)
        reserver(PROF, salle, lundi.atTime(7, 0), lundi.atTime(13, 0), "EVENEMENT", "Journée", null)
                .andExpect(status().isCreated());

        mvc.perform(get("/api/dashboard").param("du", lundi.toString()).param("au", lundi.toString())
                        .param("departementId", String.valueOf(dep)).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreSalles").value(1))
                .andExpect(jsonPath("$.chiffres.total").value(1))
                .andExpect(jsonPath("$.chiffres.heuresConfirmees").value(5.0))
                .andExpect(jsonPath("$.topSalles[0].code").value("T1"))
                .andExpect(jsonPath("$.topSalles[0].taux").value(0.5))
                .andExpect(jsonPath("$.heatmap.taux[0][0]").value(1.0))   // lundi 08:00
                .andExpect(jsonPath("$.heatmap.taux[0][5]").value(0.0))   // lundi 13:00
                .andExpect(jsonPath("$.sousUtilisees").isEmpty());

        mvc.perform(get("/api/dashboard/export.csv").param("du", lundi.toString()).param("au", lundi.toString())
                        .param("departementId", String.valueOf(dep)).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("T1;SALLE_COURS;Département test tableau;5,0;50,0")));

        mvc.perform(get("/api/dashboard").param("du", "2030-02-01").param("au", "2030-01-01")
                        .header("Authorization", admin))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ utilisateurs

    @Test
    void compteDesactiveNePeutPlusRienFaire() throws Exception {
        String admin = bearer(ADMIN);
        long id = id(mvc.perform(post("/api/utilisateurs").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "nouveau.prof@smartcampus.ma", "prenom", "Nadia",
                                "nom", "Berrada", "role", "PROFESSOR", "motDePasse", "Provisoire2026"))))
                .andExpect(status().isCreated()));
        String token = bearer("nouveau.prof@smartcampus.ma", "Provisoire2026");
        mvc.perform(get("/api/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("PROFESSOR"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/utilisateurs/" + id + "/actif")
                        .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content("{\"actif\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/login").param("email", "nouveau.prof@smartcampus.ma").param("password", "Provisoire2026"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ outils

    private static LocalDate nouveauJour() {
        return LocalDate.now().plusYears(2).plusDays(JOUR.incrementAndGet());
    }

    private ResultActions reserver(String email, long salleId, LocalDateTime debut, LocalDateTime fin, String type,
                                   String motif, String groupe) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("salleId", salleId);
        body.put("debut", debut.toString());
        body.put("fin", fin.toString());
        body.put("type", type);
        body.put("motif", motif);
        body.put("groupe", groupe);
        return mvc.perform(post("/api/reservations").header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions annuler(String email, long id, String raison) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("raison", raison);
        return mvc.perform(post("/api/reservations/" + id + "/annulation").header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions changerSalle(String email, long id, long salleId) throws Exception {
        return mvc.perform(post("/api/reservations/" + id + "/changement-salle").header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content("{\"salleId\":" + salleId + "}"));
    }

    private ResultActions alerte(String email, long salleId, LocalDateTime debut, LocalDateTime fin) throws Exception {
        return mvc.perform(post("/api/salles/" + salleId + "/alertes").header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("debut", debut.toString(), "fin", fin.toString()))));
    }

    private long salle(String code) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/salles").header("Authorization", bearer(ETUDIANT)))
                .andReturn().getResponse().getContentAsString());
        for (JsonNode s : liste) {
            if (s.get("code").asText().equals(code)) {
                return s.get("id").asLong();
            }
        }
        throw new AssertionError("Salle absente de l'inventaire : " + code);
    }

    /** Notification du type donné liée à la réservation, ou null. */
    private JsonNode notification(String email, String type, long reservationId) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/notifications/me").header("Authorization", bearer(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode n : liste) {
            if (n.get("type").asText().equals(type) && n.get("reservationId").asLong() == reservationId) {
                return n;
            }
        }
        return null;
    }

    private JsonNode notificationParType(String email, String type, String texte) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/notifications/me").header("Authorization", bearer(email)))
                .andReturn().getResponse().getContentAsString());
        for (JsonNode n : liste) {
            if (n.get("type").asText().equals(type) && n.get("message").asText().contains(texte)) {
                return n;
            }
        }
        return null;
    }

    private boolean contientId(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                               String email, long id) throws Exception {
        return contientId(req, email, id, null);
    }

    private boolean contientId(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                               String email, long id, String champ) throws Exception {
        JsonNode node = lire(mvc.perform(req.header("Authorization", bearer(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode liste = champ == null ? node : node.get(champ);
        for (JsonNode n : liste) {
            if (n.get("id").asLong() == id) {
                return true;
            }
        }
        return false;
    }

    private long id(ResultActions result) throws Exception {
        return lire(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String bearer(String email) throws Exception {
        return bearer(email, MDP);
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String cle = email + "|" + motDePasse;
        String token = TOKENS.get(cle);
        if (token == null) {
            String body = mvc.perform(post("/api/login").param("email", email).param("password", motDePasse))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            token = lire(body).get("token").asText();
            TOKENS.put(cle, token);
        }
        return "Bearer " + token;
    }

    private JsonNode lire(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new AssertionError("Réponse JSON illisible : " + body, e);
        }
    }
}
