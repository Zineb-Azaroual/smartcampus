package com.smartcampus.equipement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours complets du module Équipements (Data Show, tables, bureaux, etc.) sur l'API réelle (H2) :
 * disponibilité par stock, pic simultané exact, concurrence, workflow étudiant/prof/admin et notifications.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EquipementFlowTest {

    static final String MDP = "Campus2026!";
    static final String ADMIN = "admin@smartcampus.ma";
    static final String PROF = "prof.bennani@smartcampus.ma";
    static final String PROF2 = "prof.idrissi@smartcampus.ma";
    static final String ETUDIANT = "etudiant@smartcampus.ma";
    static final String ETUDIANT2 = "etudiant2@smartcampus.ma";
    static final String ETUDIANT3 = "etudiant3@smartcampus.ma";

    private static final AtomicInteger JOUR = new AtomicInteger(100);
    private static final Map<String, String> TOKENS = new ConcurrentHashMap<>();

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    @Test
    void inventaireInitialContientDataShowTablesEtBureaux() throws Exception {
        JsonNode tous = lire(mvc.perform(get("/api/equipements").header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(trouverCode(tous, "DS-01")).isNotNull();
        assertThat(trouverCode(tous, "TAB-01")).isNotNull();
        assertThat(trouverCode(tous, "BUR-01")).isNotNull();

        JsonNode mobilier = lire(mvc.perform(get("/api/equipements")
                        .param("categorie", "MOBILIER")
                        .header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(mobilier).allSatisfy(n -> assertThat(n.get("categorie").asText()).isEqualTo("MOBILIER"));
    }

    @Test
    void professeurReserveConfirmeEtPicSimultaneResteExact() throws Exception {
        LocalDate jour = nouveauJour();
        long eqId = creerEquipement("TEST-DS-" + jour, "Data Show Test", "AUDIOVISUEL", 8);

        // 10h-11h : 5 réservés, 11h-12h : 5 réservés (créneaux collés, jamais simultanés)
        JsonNode r1 = lire(reserver(PROF, eqId, 5, jour.atTime(10, 0), jour.atTime(11, 0), "Soutenance 1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"))
                .andReturn().getResponse().getContentAsString());
        reserver(PROF2, eqId, 5, jour.atTime(11, 0), jour.atTime(12, 0), "Soutenance 2")
                .andExpect(status().isCreated());

        assertThat(notification(PROF, "CONFIRMATION_EQUIPEMENT", r1.get("id").asLong())).isNotNull();

        // Sur 10h-12h, le pic simultané est 5 (pas 10) : il reste donc 3 exemplaires disponibles
        JsonNode eq = equipementSurCreneau(ETUDIANT, eqId, jour.atTime(10, 0), jour.atTime(12, 0));
        assertThat(eq.get("quantiteDisponible").asInt()).isEqualTo(3);
        assertThat(eq.get("disponible").asBoolean()).isTrue();

        // Demander 4 sur 10h-12h échoue (409), demander 3 réussit (201)
        reserver(PROF2, eqId, 4, jour.atTime(10, 0), jour.atTime(12, 0), "Trop")
                .andExpect(status().isConflict());
        reserver(PROF2, eqId, 3, jour.atTime(10, 0), jour.atTime(12, 0), "Juste")
                .andExpect(status().isCreated());

        // Occupation du jour renvoie les 3 créneaux confirmés
        mvc.perform(get("/api/equipements/" + eqId + "/occupation")
                        .param("jour", jour.toString())
                        .header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void memeUtilisateurPeutReserverPlusieursEquipementsSurMemeCreneau() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(14, 0);
        long ds = equipementId("DS-01");
        long tab = equipementId("TAB-01");
        long bur = equipementId("BUR-01");

        reserver(PROF, ds, 1, debut, debut.plusHours(2), "Conférence").andExpect(status().isCreated());
        reserver(PROF, tab, 4, debut, debut.plusHours(2), "Conférence").andExpect(status().isCreated());
        reserver(PROF, bur, 1, debut, debut.plusHours(2), "Conférence").andExpect(status().isCreated());
    }

    @Test
    void demandeEtudiantValidationEtRefusAutomatiqueSelonStockRestant() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long eqId = creerEquipement("TEST-VAL-" + debut.toLocalDate(), "Projecteur Salon", "AUDIOVISUEL", 5);

        long d1 = id(reserver(ETUDIANT, eqId, 3, debut, debut.plusHours(2), "Club A")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")));
        long d2 = id(reserver(ETUDIANT2, eqId, 2, debut, debut.plusHours(2), "Club B")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")));
        long d3 = id(reserver(ETUDIANT3, eqId, 3, debut, debut.plusHours(2), "Club C")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")));

        // Les demandes EN_ATTENTE ne bloquent pas le stock
        JsonNode avant = equipementSurCreneau(ETUDIANT, eqId, debut, debut.plusHours(2));
        assertThat(avant.get("quantiteDisponible").asInt()).isEqualTo(5);
        assertThat(avant.get("demandesEnAttente").asInt()).isEqualTo(3);

        // L'admin est notifié
        assertThat(notification(ADMIN, "NOUVELLE_DEMANDE_EQUIPEMENT", d1)).isNotNull();

        // Admin valide d1 (3/5) : d2 (2 unités) tient encore dans le stock restant (2), d3 (3) est refusée
        mvc.perform(post("/api/reservations-equipements/" + d1 + "/validation")
                        .header("Authorization", bearer(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"));

        assertThat(notification(ETUDIANT, "CONFIRMATION_EQUIPEMENT", d1)).isNotNull();
        assertThat(notification(ETUDIANT3, "REFUS_EQUIPEMENT", d3)).isNotNull();
        assertThat(notification(ETUDIANT2, "REFUS_EQUIPEMENT", d2)).isNull();

        // d2 est toujours EN_ATTENTE et peut être validée
        mvc.perform(post("/api/reservations-equipements/" + d2 + "/validation")
                        .header("Authorization", bearer(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"));
    }

    @Test
    void refusEtAnnulationAvecRaisonEtControleDAcces() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(15, 0);
        long eqId = creerEquipement("TEST-ANN-" + debut.toLocalDate(), "Bureau Test", "MOBILIER", 4);

        // Refus
        long d = id(reserver(ETUDIANT, eqId, 1, debut, debut.plusHours(2), "Stand"));
        mvc.perform(post("/api/reservations-equipements/" + d + "/refus")
                        .header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations-equipements/" + d + "/refus")
                        .header("Authorization", bearer(ETUDIANT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\"test\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/reservations-equipements/" + d + "/refus")
                        .header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"raison\":\"Réservé aux examens.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSEE"));
        assertThat(notification(ETUDIANT, "REFUS_EQUIPEMENT", d).get("message").asText())
                .contains("Réservé aux examens.");

        // Annulation
        long r = id(reserver(PROF, eqId, 4, debut, debut.plusHours(2), "Jury"));
        // Un tiers reçoit 404
        annuler(ETUDIANT, r, "intrus").andExpect(status().isNotFound());
        // Admin doit fournir une raison
        annuler(ADMIN, r, null).andExpect(status().isBadRequest());
        annuler(ADMIN, r, "Maintenance").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("ANNULEE"));
        assertThat(notification(PROF, "ANNULATION_EQUIPEMENT", r).get("message").asText()).contains("Maintenance");

        // Stock immédiatement libéré
        assertThat(equipementSurCreneau(ETUDIANT, eqId, debut, debut.plusHours(2)).get("quantiteDisponible").asInt())
                .isEqualTo(4);

        // Propriétaire annule la sienne sans raison ni auto-notification
        long r2 = id(reserver(ETUDIANT, eqId, 1, debut, debut.plusHours(1), "Club"));
        annuler(ETUDIANT, r2, null).andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("ANNULEE"));
        assertThat(notification(ETUDIANT, "ANNULATION_EQUIPEMENT", r2)).isNull();
    }

    @Test
    void reglesValidationEtSecurite() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(10, 0);
        long eqId = creerEquipement("TEST-REG-" + debut.toLocalDate(), "Table Test", "MOBILIER", 3);

        // Sans auth -> 401
        mvc.perform(get("/api/equipements")).andExpect(status().isUnauthorized());
        // Routes admin -> 403
        for (String route : new String[]{
                "/api/reservations-equipements/en-attente",
                "/api/reservations-equipements?du=2030-01-01&au=2030-01-02"}) {
            mvc.perform(get(route).header("Authorization", bearer(ETUDIANT))).andExpect(status().isForbidden());
            mvc.perform(get(route).header("Authorization", bearer(PROF))).andExpect(status().isForbidden());
        }
        // Admin ne réserve pas
        reserver(ADMIN, eqId, 1, debut, debut.plusHours(1), "Test").andExpect(status().isForbidden());
        // Quantité > stock total
        reserver(PROF, eqId, 4, debut, debut.plusHours(1), "Trop").andExpect(status().isBadRequest());
        // Créneau invalide / passé / > 12h
        reserver(PROF, eqId, 1, debut, debut, "Invalide").andExpect(status().isBadRequest());
        reserver(PROF, eqId, 1, LocalDateTime.now().minusDays(1), LocalDateTime.now().minusDays(1).plusHours(1), "Passé")
                .andExpect(status().isBadRequest());
        reserver(PROF, eqId, 1, debut, debut.plusHours(13), "Trop long").andExpect(status().isBadRequest());
    }

    @Test
    void reservationsSimultaneesRespectentLeStock() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(16, 0);
        long eqId = creerEquipement("TEST-CONC-" + debut.toLocalDate(), "Micro Concurrence", "AUDIOVISUEL", 3);

        String[] profs = {PROF, PROF2, "prof.amrani@smartcampus.ma", "prof.alaoui@smartcampus.ma",
                "prof.berrada@smartcampus.ma", "prof.sebti@smartcampus.ma", "prof.ouazzani@smartcampus.ma",
                "prof.elmansouri@smartcampus.ma"};
        for (String p : profs) {
            bearer(p);
        }

        ExecutorService pool = Executors.newFixedThreadPool(profs.length);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<Integer>> resultats = new ArrayList<>();
        for (String p : profs) {
            resultats.add(pool.submit(() -> {
                depart.await();
                return reserver(p, eqId, 1, debut, debut.plusHours(2), "Conférence")
                        .andReturn().getResponse().getStatus();
            }));
        }
        depart.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : resultats) {
            codes.add(f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(codes).containsOnly(201, 409);
        assertThat(codes.stream().filter(c -> c == 201).count()).isEqualTo(3);
    }

    @Test
    void gestionCatalogueAdminEtDesactivation() throws Exception {
        LocalDateTime debut = nouveauJour().atTime(9, 0);
        String code = "TEST-ADM-" + debut.toLocalDate();
        // Un prof ne peut pas créer un équipement
        mvc.perform(post("/api/equipements").header("Authorization", bearer(PROF))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "nom", "Interdit",
                                "categorie", "AUTRE", "quantiteTotale", 2))))
                .andExpect(status().isForbidden());

        long eqId = creerEquipement(code, "Tableau Blanc Mobile", "MOBILIER", 5);
        // Code en doublon -> 409
        mvc.perform(post("/api/equipements").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code.toLowerCase(), "nom", "Doublon",
                                "categorie", "MOBILIER", "quantiteTotale", 2))))
                .andExpect(status().isConflict());

        // Réserver 4 unités empêche de réduire le stock à 3
        reserver(PROF, eqId, 4, debut, debut.plusHours(2), "Atelier").andExpect(status().isCreated());
        mvc.perform(put("/api/equipements/" + eqId).header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "nom", "Tableau Blanc Mobile",
                                "categorie", "MOBILIER", "quantiteTotale", 3))))
                .andExpect(status().isConflict());

        // Désactivation : masqué aux non-admins et plus réservable
        mvc.perform(patch("/api/equipements/" + eqId + "/actif").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"actif\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(false));

        JsonNode vuParEtudiant = lire(mvc.perform(get("/api/equipements")
                        .param("inclureInactifs", "true")
                        .header("Authorization", bearer(ETUDIANT)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(trouverCode(vuParEtudiant, code)).isNull();

        JsonNode vuParAdmin = lire(mvc.perform(get("/api/equipements")
                        .param("inclureInactifs", "true")
                        .header("Authorization", bearer(ADMIN)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(trouverCode(vuParAdmin, code)).isNotNull();

        reserver(PROF, eqId, 1, debut.plusDays(1), debut.plusDays(1).plusHours(1), "Bloqué")
                .andExpect(status().isConflict());
    }

    // ------------------------------------------------------------------ outils

    private static LocalDate nouveauJour() {
        return LocalDate.now().plusYears(2).plusDays(JOUR.incrementAndGet());
    }

    private long creerEquipement(String code, String nom, String categorie, int quantite) throws Exception {
        Map<String, Object> body = Map.of(
                "code", code,
                "nom", nom,
                "categorie", categorie,
                "quantiteTotale", quantite,
                "description", "Équipement de test");
        return id(mvc.perform(post("/api/equipements").header("Authorization", bearer(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()));
    }

    private ResultActions reserver(String email, long equipementId, int quantite,
                                   LocalDateTime debut, LocalDateTime fin, String motif) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("equipementId", equipementId);
        body.put("quantite", quantite);
        body.put("debut", debut.toString());
        body.put("fin", fin.toString());
        body.put("motif", motif);
        return mvc.perform(post("/api/reservations-equipements").header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions annuler(String email, long id, String raison) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("raison", raison);
        return mvc.perform(post("/api/reservations-equipements/" + id + "/annulation")
                .header("Authorization", bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private long equipementId(String code) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/equipements").header("Authorization", bearer(ETUDIANT)))
                .andReturn().getResponse().getContentAsString());
        JsonNode found = trouverCode(liste, code);
        if (found == null) {
            throw new AssertionError("Équipement absent de l'inventaire : " + code);
        }
        return found.get("id").asLong();
    }

    private JsonNode equipementSurCreneau(String email, long eqId, LocalDateTime debut, LocalDateTime fin) throws Exception {
        JsonNode liste = lire(mvc.perform(get("/api/equipements")
                        .param("debut", debut.toString())
                        .param("fin", fin.toString())
                        .header("Authorization", bearer(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode eq : liste) {
            if (eq.get("id").asLong() == eqId) {
                return eq;
            }
        }
        throw new AssertionError("Équipement introuvable dans la liste : " + eqId);
    }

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

    private static JsonNode trouverCode(JsonNode liste, String code) {
        for (JsonNode n : liste) {
            if (n.get("code").asText().equals(code)) {
                return n;
            }
        }
        return null;
    }

    private long id(ResultActions result) throws Exception {
        return lire(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String bearer(String email) throws Exception {
        String token = TOKENS.get(email);
        if (token == null) {
            String body = mvc.perform(post("/api/login").param("email", email).param("password", MDP))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            token = lire(body).get("token").asText();
            TOKENS.put(email, token);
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
