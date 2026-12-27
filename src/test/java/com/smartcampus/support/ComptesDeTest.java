package com.smartcampus.support;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.Role;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class ComptesDeTest implements ApplicationRunner {

    public static final String MOT_DE_PASSE = "Campus2026!";

    private record Compte(String email, Role role, String prenom, String nom, String groupe) {
    }

    private static final List<Compte> COMPTES = List.of(
            new Compte("prof.bennani@smartcampus.ma", Role.PROFESSOR, "Karim", "Bennani", null),
            new Compte("prof.idrissi@smartcampus.ma", Role.PROFESSOR, "Salma", "Idrissi", null),
            new Compte("prof.amrani@smartcampus.ma", Role.PROFESSOR, "Youssef", "Amrani", null),
            new Compte("prof.alaoui@smartcampus.ma", Role.PROFESSOR, "Hicham", "Alaoui", null),
            new Compte("prof.berrada@smartcampus.ma", Role.PROFESSOR, "Khadija", "Berrada", null),
            new Compte("prof.sebti@smartcampus.ma", Role.PROFESSOR, "Amina", "Sebti", null),
            new Compte("prof.ouazzani@smartcampus.ma", Role.PROFESSOR, "Rachid", "Ouazzani", null),
            new Compte("prof.elmansouri@smartcampus.ma", Role.PROFESSOR, "Leila", "El Mansouri", null),
            new Compte("etudiant@smartcampus.ma", Role.STUDENT, "Sara", "El Fassi", "INFO-2"),
            new Compte("etudiant2@smartcampus.ma", Role.STUDENT, "Omar", "Tazi", "INFO-2"),
            new Compte("etudiant3@smartcampus.ma", Role.STUDENT, "Imane", "Chraibi", "RESEAUX-1"),
            new Compte("etudiant4@smartcampus.ma", Role.STUDENT, "Mehdi", "Alami", "ELEC-1"));

    private final SpringDataUserRepository users;
    private final LoginService loginService;
    private final TransactionTemplate tx;

    public ComptesDeTest(SpringDataUserRepository users, LoginService loginService,
                         PlatformTransactionManager transactionManager) {
        this.users = users;
        this.loginService = loginService;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            for (Compte c : COMPTES) {
                if (users.findByEmail(c.email()).isPresent()) {
                    continue;
                }
                loginService.register(c.email(), MOT_DE_PASSE, c.role().name());
                UserEntity u = users.findByEmail(c.email()).orElseThrow();
                u.setIdentite(c.prenom(), c.nom(), c.groupe());
            }
        });
    }
}
