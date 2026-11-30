package com.smartcampus.demo;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.Role;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.reservation.Reservation;
import com.smartcampus.reservation.ReservationRepository;
import com.smartcampus.reservation.StatutReservation;
import com.smartcampus.reservation.TypeReservation;
import com.smartcampus.room.Departement;
import com.smartcampus.room.DepartementRepository;
import com.smartcampus.room.Salle;
import com.smartcampus.room.SalleRepository;
import com.smartcampus.room.TypeSalle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Jeu de données de démonstration (soutenance) : départements et 16 salles de la conception,
 * comptes de chaque rôle, emploi du temps de 9 groupes sur 10 semaines, événements, demandes en attente.
 * Créé seulement si la base n'a encore aucune salle. Désactivable : SC_DEMO_DATA=false.
 */
@Component
@ConditionalOnProperty(name = "smartcampus.demo-data", havingValue = "true")
public class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private record Compte(String email, Role role, String prenom, String nom, String groupe) {
    }

    record Cours(String groupe, String prof, String salle, DayOfWeek jour, LocalTime debut, String matiere) {
    }

    private static final LocalTime S1 = LocalTime.of(8, 30);
    private static final LocalTime S2 = LocalTime.of(10, 30);
    private static final LocalTime S3 = LocalTime.of(14, 0);

    private static final List<Cours> EMPLOI_DU_TEMPS = List.of(
            new Cours("INFO-2", "prof.bennani", "C1", DayOfWeek.MONDAY, S1, "Bases de données"),
            new Cours("INFO-2", "prof.bennani", "Info 1", DayOfWeek.MONDAY, S2, "TP Bases de données"),
            new Cours("INFO-2", "prof.idrissi", "C2", DayOfWeek.TUESDAY, S1, "Génie logiciel"),
            new Cours("INFO-2", "prof.idrissi", "Info 2", DayOfWeek.WEDNESDAY, S2, "TP DevOps"),
            new Cours("INFO-2", "prof.bennani", "Amphi 1", DayOfWeek.THURSDAY, S3, "Recherche opérationnelle"),
            new Cours("INFO-2", "prof.idrissi", "C1", DayOfWeek.FRIDAY, S1, "Architecture logicielle"),
            new Cours("RESEAUX-1", "prof.amrani", "B1", DayOfWeek.MONDAY, S1, "Sécurité des réseaux"),
            new Cours("RESEAUX-1", "prof.amrani", "B2", DayOfWeek.TUESDAY, S2, "Cryptographie"),
            new Cours("RESEAUX-1", "prof.idrissi", "B1", DayOfWeek.WEDNESDAY, S1, "Systèmes d'exploitation"),
            new Cours("RESEAUX-1", "prof.amrani", "Info 1", DayOfWeek.THURSDAY, S1, "TP Pare-feu"),
            new Cours("RESEAUX-1", "prof.amrani", "B3", DayOfWeek.FRIDAY, S3, "Routage"),
            new Cours("ELEC-1", "prof.bennani", "A1", DayOfWeek.MONDAY, S3, "Électronique numérique"),
            new Cours("ELEC-1", "prof.amrani", "A2", DayOfWeek.TUESDAY, S1, "Automatique"),
            new Cours("ELEC-1", "prof.bennani", "A1", DayOfWeek.WEDNESDAY, S3, "Électrotechnique"),
            new Cours("ELEC-1", "prof.amrani", "A3", DayOfWeek.THURSDAY, S2, "Traitement du signal"));

    /** Groupes dont l'emploi du temps est complété automatiquement (sans conflit de salle, d'enseignant ni de groupe). */
    private record Groupe(String nom, List<String> salles, List<String> profs, List<String> matieres) {
    }

    private static final int COURS_PAR_SEMAINE = 12;
    private static final LocalTime S4 = LocalTime.of(16, 0);

    private static final List<Groupe> GROUPES = List.of(
            new Groupe("INFO-2", List.of("C1", "C2", "Info 1", "Info 2"), List.of("prof.bennani", "prof.alaoui"),
                    List.of("Analyse numérique", "Réseaux informatiques", "Anglais technique", "TP Java", "Projet tutoré")),
            new Groupe("RESEAUX-1", List.of("B1", "B2", "B3", "Info 2"), List.of("prof.amrani", "prof.sebti"),
                    List.of("Administration Linux", "Virtualisation", "Anglais technique", "TP Supervision")),
            new Groupe("ELEC-1", List.of("A1", "A2", "A3"), List.of("prof.amrani", "prof.ouazzani"),
                    List.of("Électronique de puissance", "Capteurs", "Mathématiques appliquées", "TP Microcontrôleurs")),
            new Groupe("INFO-1", List.of("C2", "C3", "Info 1", "Amphi 2"), List.of("prof.alaoui", "prof.berrada"),
                    List.of("Algorithmique", "Programmation C", "Systèmes d'information", "Probabilités", "TP Programmation")),
            new Groupe("INFO-3", List.of("C3", "C1", "Info 2"), List.of("prof.berrada", "prof.idrissi"),
                    List.of("Intelligence artificielle", "Big data", "Cloud", "Gestion de projet", "TP Machine learning")),
            new Groupe("RESEAUX-2", List.of("B2", "B3", "Info 1"), List.of("prof.sebti", "prof.elmansouri"),
                    List.of("Sécurité offensive", "Réseaux mobiles", "Audit de sécurité", "TP Forensique")),
            new Groupe("ELEC-2", List.of("A2", "A3", "A1"), List.of("prof.ouazzani", "prof.elmansouri"),
                    List.of("Systèmes embarqués", "Énergies renouvelables", "Commande des machines", "TP Automates")),
            new Groupe("GP-1", List.of("E1", "E2", "Amphithéâtre"), List.of("prof.elmansouri", "prof.ouazzani"),
                    List.of("Thermodynamique", "Chimie industrielle", "Mécanique des fluides", "TP Génie chimique")),
            new Groupe("GP-2", List.of("E2", "E1", "Amphi 2"), List.of("prof.berrada", "prof.sebti"),
                    List.of("Procédés de séparation", "Réacteurs chimiques", "Qualité et sécurité", "TP Procédés")));

    /** Emploi du temps hebdomadaire : les cours écrits à la main, complétés jusqu'à 12 cours par groupe. */
    static List<Cours> emploiDuTemps() {
        List<Cours> liste = new ArrayList<>(EMPLOI_DU_TEMPS);
        java.util.Set<String> pris = new java.util.HashSet<>();
        for (Cours c : liste) {
            reserverCreneau(pris, c);
        }
        List<DayOfWeek> jours = List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        List<LocalTime> heures = List.of(S1, S2, S3, S4);
        for (int g = 0; g < GROUPES.size(); g++) {
            Groupe groupe = GROUPES.get(g);
            long deja = liste.stream().filter(c -> c.groupe().equals(groupe.nom())).count();
            int matiere = 0;
            // Parcours des 22 créneaux de la semaine, décalé par groupe pour répartir les cours
            for (int k = 0; k < jours.size() * heures.size() && deja < COURS_PAR_SEMAINE; k++) {
                int index = (k * 5 + g * 3) % (jours.size() * heures.size());
                DayOfWeek jour = jours.get(index / heures.size());
                LocalTime heure = heures.get(index % heures.size());
                if (jour == DayOfWeek.SATURDAY && heure.isAfter(S2)) {
                    continue; // le samedi : matin seulement
                }
                for (String salle : groupe.salles()) {
                    String prof = groupe.profs().get((int) (deja % groupe.profs().size()));
                    Cours c = new Cours(groupe.nom(), prof, salle, jour, heure,
                            groupe.matieres().get(matiere % groupe.matieres().size()));
                    if (creneauLibre(pris, c)) {
                        reserverCreneau(pris, c);
                        liste.add(c);
                        deja++;
                        matiere++;
                        break;
                    }
                }
            }
        }
        return liste;
    }

    private static boolean creneauLibre(java.util.Set<String> pris, Cours c) {
        String moment = "|" + c.jour() + "|" + c.debut();
        return !pris.contains("salle:" + c.salle() + moment) && !pris.contains("prof:" + c.prof() + moment)
                && !pris.contains("groupe:" + c.groupe() + moment);
    }

    private static void reserverCreneau(java.util.Set<String> pris, Cours c) {
        String moment = "|" + c.jour() + "|" + c.debut();
        pris.add("salle:" + c.salle() + moment);
        pris.add("prof:" + c.prof() + moment);
        pris.add("groupe:" + c.groupe() + moment);
    }

    private static final String[] EVENEMENTS = {
            "Réunion du club informatique", "Conférence : cybersécurité", "Répétition du club théâtre",
            "Hackathon", "Soutenance blanche", "Assemblée du bureau des étudiants", "Atelier CV et entretiens",
            "Séminaire de recherche"};
    private static final String[] RAISONS_REFUS = {
            "Salle réservée pour un examen.", "Demande trop tardive.", "Capacité insuffisante pour l'événement."};
    private static final String[] SALLES_EVENEMENT = {"Amphi 1", "Amphi 2", "Amphithéâtre", "C3", "E1", "B3"};

    private final SpringDataUserRepository users;
    private final LoginService loginService;
    private final DepartementRepository departements;
    private final SalleRepository salles;
    private final ReservationRepository reservations;
    private final TransactionTemplate tx;
    private final Clock clock;

    public DemoDataLoader(SpringDataUserRepository users, LoginService loginService,
                          DepartementRepository departements, SalleRepository salles,
                          ReservationRepository reservations, PlatformTransactionManager transactionManager,
                          Clock clock) {
        this.users = users;
        this.loginService = loginService;
        this.departements = departements;
        this.salles = salles;
        this.reservations = reservations;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            Map<String, UserEntity> comptes = creerComptes();
            if (salles.count() > 0) {
                log.info("Données de démonstration déjà présentes : rien à créer.");
                return;
            }
            Map<String, Salle> parCode = creerSalles();
            int n = creerReservations(comptes, parCode);
            log.info("Données de démonstration créées : {} salles, {} réservations.", parCode.size(), n);
        });
    }

    // ---------------------------------------------------------------- comptes

    private Map<String, UserEntity> creerComptes() {
        String emailEtudiant = env("SC_DEMO_EMAIL", "etudiant@smartcampus.ma");
        String motDePasse = env("SC_DEMO_PASSWORD", "Campus2026!");
        List<Compte> liste = List.of(
                new Compte("admin@smartcampus.ma", Role.ADMIN, "Secrétaire", "Général", null),
                new Compte("prof.bennani@smartcampus.ma", Role.PROFESSOR, "Karim", "Bennani", null),
                new Compte("prof.idrissi@smartcampus.ma", Role.PROFESSOR, "Salma", "Idrissi", null),
                new Compte("prof.amrani@smartcampus.ma", Role.PROFESSOR, "Youssef", "Amrani", null),
                new Compte("prof.alaoui@smartcampus.ma", Role.PROFESSOR, "Hicham", "Alaoui", null),
                new Compte("prof.berrada@smartcampus.ma", Role.PROFESSOR, "Khadija", "Berrada", null),
                new Compte("prof.sebti@smartcampus.ma", Role.PROFESSOR, "Amina", "Sebti", null),
                new Compte("prof.ouazzani@smartcampus.ma", Role.PROFESSOR, "Rachid", "Ouazzani", null),
                new Compte("prof.elmansouri@smartcampus.ma", Role.PROFESSOR, "Leila", "El Mansouri", null),
                new Compte(emailEtudiant, Role.STUDENT, "Sara", "El Fassi", "INFO-2"),
                new Compte("etudiant2@smartcampus.ma", Role.STUDENT, "Omar", "Tazi", "INFO-2"),
                new Compte("etudiant3@smartcampus.ma", Role.STUDENT, "Imane", "Chraibi", "RESEAUX-1"),
                new Compte("etudiant4@smartcampus.ma", Role.STUDENT, "Mehdi", "Alami", "ELEC-1"));

        Map<String, UserEntity> parCle = new HashMap<>();
        for (Compte c : liste) {
            String email = c.email().trim().toLowerCase();
            UserEntity u = users.findByEmail(email).orElseGet(() -> {
                loginService.register(email, motDePasse, c.role().name());
                return users.findByEmail(email).orElseThrow();
            });
            if (u.getNom() == null) {
                u.setIdentite(c.prenom(), c.nom(), c.groupe());
            }
            parCle.put(email.substring(0, email.indexOf('@')), u);
        }
        return parCle;
    }

    // ---------------------------------------------------------------- salles (conception/README.md)

    private Map<String, Salle> creerSalles() {
        Departement elec = departements.save(new Departement("Électrique"));
        Departement reseaux = departements.save(new Departement("Réseaux et Cybersécurité"));
        Departement mathInfo = departements.save(new Departement("Mathématiques et Informatique"));
        Departement procedes = departements.save(new Departement("Génie des Procédés"));

        List<Salle> liste = new ArrayList<>();
        for (String code : List.of("A1", "A2", "A3")) {
            liste.add(new Salle(code, TypeSalle.SALLE_COURS, 40, elec));
        }
        for (String code : List.of("B1", "B2", "B3")) {
            liste.add(new Salle(code, TypeSalle.SALLE_COURS, 40, reseaux));
        }
        for (String code : List.of("C1", "C2", "C3")) {
            liste.add(new Salle(code, TypeSalle.SALLE_COURS, 40, mathInfo));
        }
        liste.add(new Salle("Info 1", TypeSalle.SALLE_INFO, 30, mathInfo));
        liste.add(new Salle("Info 2", TypeSalle.SALLE_INFO, 30, mathInfo));
        liste.add(new Salle("E1", TypeSalle.SALLE_COURS, 35, procedes));
        liste.add(new Salle("E2", TypeSalle.SALLE_COURS, 35, procedes));
        liste.add(new Salle("Amphi 1", TypeSalle.AMPHI, 150, null));
        liste.add(new Salle("Amphi 2", TypeSalle.AMPHI, 150, null));
        liste.add(new Salle("Amphithéâtre", TypeSalle.AMPHI, 300, null));

        Map<String, Salle> parCode = new HashMap<>();
        salles.saveAll(liste).forEach(s -> parCode.put(s.getCode(), s));
        return parCode;
    }

    // ---------------------------------------------------------------- réservations

    private int creerReservations(Map<String, UserEntity> comptes, Map<String, Salle> salles) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate lundiCourant = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Random random = new Random(42); // déterministe : mêmes données à chaque démo
        UserEntity admin = comptes.get("admin");
        List<UserEntity> etudiants = List.of(comptes.get(cle(env("SC_DEMO_EMAIL", "etudiant@smartcampus.ma"))),
                comptes.get("etudiant2"), comptes.get("etudiant3"), comptes.get("etudiant4"));
        List<UserEntity> profs = List.of(comptes.get("prof.bennani"), comptes.get("prof.idrissi"),
                comptes.get("prof.amrani"));
        List<Reservation> toutes = new ArrayList<>();
        List<Cours> emploiDuTemps = emploiDuTemps();

        for (int semaine = -6; semaine <= 3; semaine++) {
            LocalDate lundi = lundiCourant.plusWeeks(semaine);

            // Cours de l'emploi du temps
            for (Cours c : emploiDuTemps) {
                LocalDateTime debut = lundi.with(TemporalAdjusters.nextOrSame(c.jour())).atTime(c.debut());
                Reservation r = new Reservation(salles.get(c.salle()), comptes.get(c.prof()), debut,
                        debut.plusHours(2), "Cours : " + c.matiere(), TypeReservation.COURS,
                        StatutReservation.CONFIRMEE, c.groupe(), debut.minusWeeks(3));
                if (debut.isBefore(now)) {
                    r.marquerRappelEnvoye();
                    if (random.nextInt(25) == 0) {
                        r.forcerStatut(StatutReservation.ANNULEE, null, "Enseignant absent.");
                    }
                }
                toutes.add(r);
            }

            // Événements : quatre par semaine, en dehors des cours
            for (int i = 0; i < 4; i++) {
                Salle salle = salles.get(SALLES_EVENEMENT[random.nextInt(SALLES_EVENEMENT.length)]);
                DayOfWeek jour = DayOfWeek.of(1 + random.nextInt(6));
                LocalTime heure = jour == DayOfWeek.SATURDAY ? LocalTime.of(9 + random.nextInt(3), 0)
                        : List.of(LocalTime.of(12, 30), LocalTime.of(16, 0), LocalTime.of(16, 30)).get(random.nextInt(3));
                LocalDateTime debut = lundi.with(TemporalAdjusters.nextOrSame(jour)).atTime(heure);
                LocalDateTime fin = debut.plusMinutes(90);
                if (occupee(toutes, salle, debut, fin)) {
                    continue;
                }
                boolean parEtudiant = random.nextInt(3) > 0;
                UserEntity demandeur = parEtudiant ? etudiants.get(random.nextInt(etudiants.size()))
                        : profs.get(random.nextInt(profs.size()));
                String motif = EVENEMENTS[random.nextInt(EVENEMENTS.length)];
                StatutReservation statut = parEtudiant ? StatutReservation.EN_ATTENTE : StatutReservation.CONFIRMEE;
                Reservation r = new Reservation(salle, demandeur, debut, fin, motif, TypeReservation.EVENEMENT,
                        statut, null, debut.minusDays(5 + random.nextInt(10)));
                if (debut.isBefore(now)) {
                    r.marquerRappelEnvoye();
                    int tirage = random.nextInt(10);
                    if (parEtudiant && tirage < 2) {
                        r.forcerStatut(StatutReservation.REFUSEE, admin,
                                RAISONS_REFUS[random.nextInt(RAISONS_REFUS.length)]);
                    } else if (tirage == 9) {
                        r.forcerStatut(StatutReservation.ANNULEE, null, "annulée par " + demandeur.nomComplet());
                    } else {
                        r.forcerStatut(StatutReservation.CONFIRMEE, parEtudiant ? admin : null, null);
                    }
                } else if (parEtudiant && semaine >= 2) {
                    r.forcerStatut(StatutReservation.CONFIRMEE, admin, null);
                }
                // Les autres demandes d'étudiants à venir restent EN_ATTENTE : l'administrateur les traite.
                toutes.add(r);
            }
        }

        // Une réservation qui commence dans 35 minutes : son rappel part environ 5 minutes après le démarrage.
        LocalDateTime debutRappel = now.plusMinutes(35).truncatedTo(ChronoUnit.MINUTES);
        for (String code : List.of("E2", "E1", "C3", "A3")) {
            Salle salle = salles.get(code);
            if (!occupee(toutes, salle, debutRappel, debutRappel.plusHours(1))) {
                toutes.add(new Reservation(salle, comptes.get("prof.bennani"), debutRappel,
                        debutRappel.plusHours(1), "Réunion pédagogique", TypeReservation.EVENEMENT,
                        StatutReservation.CONFIRMEE, null, now));
                break;
            }
        }

        reservations.saveAll(toutes);
        return toutes.size();
    }

    private static boolean occupee(List<Reservation> liste, Salle salle, LocalDateTime debut, LocalDateTime fin) {
        return liste.stream().anyMatch(r -> r.getSalle() == salle
                && (r.getStatut() == StatutReservation.CONFIRMEE || r.getStatut() == StatutReservation.EN_ATTENTE)
                && r.getDebut().isBefore(fin) && r.getFin().isAfter(debut));
    }

    private static String cle(String email) {
        String e = email.trim().toLowerCase();
        return e.substring(0, e.indexOf('@'));
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
