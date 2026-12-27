package com.smartcampus.config;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.Role;
import com.smartcampus.equipement.CategorieEquipement;
import com.smartcampus.equipement.Equipement;
import com.smartcampus.equipement.EquipementRepository;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.room.Departement;
import com.smartcampus.room.DepartementRepository;
import com.smartcampus.room.Salle;
import com.smartcampus.room.SalleRepository;
import com.smartcampus.room.TypeSalle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InitialisationCampus implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialisationCampus.class);
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final SpringDataUserRepository users;
    private final LoginService loginService;
    private final DepartementRepository departements;
    private final SalleRepository salles;
    private final EquipementRepository equipements;
    private final TransactionTemplate tx;
    private final String adminEmail;
    private final String adminPassword;
    private final boolean inventaireSalles;
    private final boolean inventaireEquipements;

    public InitialisationCampus(SpringDataUserRepository users, LoginService loginService,
                                DepartementRepository departements, SalleRepository salles,
                                EquipementRepository equipements,
                                PlatformTransactionManager transactionManager,
                                @Value("${smartcampus.admin.email:admin@smartcampus.ma}") String adminEmail,
                                @Value("${smartcampus.admin.password:}") String adminPassword,
                                @Value("${smartcampus.inventaire-salles:true}") boolean inventaireSalles,
                                @Value("${smartcampus.inventaire-equipements:true}") boolean inventaireEquipements) {
        this.users = users;
        this.loginService = loginService;
        this.departements = departements;
        this.salles = salles;
        this.equipements = equipements;
        this.tx = new TransactionTemplate(transactionManager);
        this.adminEmail = adminEmail.trim().toLowerCase();
        this.adminPassword = adminPassword;
        this.inventaireSalles = inventaireSalles;
        this.inventaireEquipements = inventaireEquipements;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            creerPremierAdministrateur();
            if (inventaireSalles && salles.count() == 0) {
                int n = creerInventaireSalles();
                log.info("Inventaire initial créé : {} salles.", n);
            }
            if (inventaireEquipements && equipements.count() == 0) {
                int n = creerInventaireEquipements();
                log.info("Inventaire initial créé : {} équipements.", n);
            }
        });
    }

    private void creerPremierAdministrateur() {
        if (!users.findByRoleAndActiveTrue(Role.ADMIN.name()).isEmpty() || users.findByEmail(adminEmail).isPresent()) {
            return;
        }
        boolean genere = adminPassword == null || adminPassword.isBlank();
        String motDePasse = genere ? motDePasseAleatoire() : adminPassword;
        loginService.register(adminEmail, motDePasse, Role.ADMIN.name());
        UserEntity admin = users.findByEmail(adminEmail).orElseThrow();
        admin.setIdentite(null, "Administration", null);
        if (genere) {
            log.warn("""

                    ================================================================
                     Premier compte administrateur créé
                       e-mail       : {}
                       mot de passe : {}
                     Notez-le maintenant : il ne sera plus affiché.
                     Pour le choisir vous-même : variable SC_ADMIN_PASSWORD.
                    ================================================================""", adminEmail, motDePasse);
        } else {
            log.info("Premier compte administrateur créé : {}", adminEmail);
        }
    }

    private int creerInventaireSalles() {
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
        salles.saveAll(liste);
        return liste.size();
    }

    private int creerInventaireEquipements() {
        List<Equipement> liste = List.of(
                new Equipement("DS-01", "Data Show", CategorieEquipement.AUDIOVISUEL, 8,
                        "Vidéoprojecteur portable HDMI / VGA avec télécommande."),
                new Equipement("EC-01", "Écran de projection", CategorieEquipement.AUDIOVISUEL, 4,
                        "Écran trépied portable pour présentations et soutenances."),
                new Equipement("MIC-01", "Microphone sans fil", CategorieEquipement.AUDIOVISUEL, 6,
                        "Micro HF pour conférences et amphithéâtres."),
                new Equipement("TAB-01", "Table pliante", CategorieEquipement.MOBILIER, 25,
                        "Table rectangulaire pliante pour ateliers, examens ou événements."),
                new Equipement("BUR-01", "Bureau mobile", CategorieEquipement.MOBILIER, 10,
                        "Bureau / pupitre roulant pour jurys ou présentations."),
                new Equipement("CHA-01", "Chaise supplémentaire", CategorieEquipement.MOBILIER, 40,
                        "Chaise empilable pour événements et réunions."),
                new Equipement("RAL-01", "Rallonge / Multiprise", CategorieEquipement.INFORMATIQUE, 12,
                        "Rallonge 5 m avec bloc 5 prises protégé."),
                new Equipement("PC-01", "Ordinateur portable de prêt", CategorieEquipement.INFORMATIQUE, 5,
                        "PC portable avec chargeur et adaptateur HDMI."));
        equipements.saveAll(liste);
        return liste.size();
    }

    private static String motDePasseAleatoire() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
