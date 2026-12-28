package com.smartcampus.motdepasse;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.LoginResult;
import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.PasswordHasher;
import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SC-22 : mot de passe oublié (lien par e-mail) et changement de mot de passe.
 * Les liens restent en mémoire, comme les sessions : un redémarrage les annule, il suffit d'en redemander un.
 */
@Service
public class MotDePasseService {

    static final Duration VALIDITE = Duration.ofMinutes(30);
    static final Duration DELAI_ENTRE_DEMANDES = Duration.ofMinutes(1);
    private static final String LIEN_INVALIDE = "Ce lien n'est plus valable. Demandez-en un nouveau.";

    /** Seule l'empreinte du jeton est gardée. Un seul lien valable par utilisateur. */
    private record Demande(String empreinte, Instant creeeLe) {
    }

    private final SpringDataUserRepository users;
    private final LoginService loginService;
    private final PasswordHasher hasher;
    private final MotDePasseMailer mailer;
    private final Clock clock;
    private final Map<Long, Demande> demandes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public MotDePasseService(SpringDataUserRepository users, LoginService loginService, PasswordHasher hasher,
                             MotDePasseMailer mailer, Clock clock) {
        this.users = users;
        this.loginService = loginService;
        this.hasher = hasher;
        this.mailer = mailer;
        this.clock = clock;
    }

    /** Ne dit jamais si le compte existe : la réponse est la même dans tous les cas. */
    public void demanderLien(String email) {
        users.findByEmail(email.trim().toLowerCase(Locale.ROOT)).filter(UserEntity::isActive).ifPresent(u -> {
            String jeton = nouveauJeton();
            Demande nouvelle = new Demande(empreinte(jeton), clock.instant());
            Demande retenue = demandes.compute(u.getId(), (id, d) ->
                    d != null && clock.instant().isBefore(d.creeeLe().plus(DELAI_ENTRE_DEMANDES)) ? d : nouvelle);
            if (retenue == nouvelle) {
                mailer.envoyerLien(u.getEmail(), u.nomComplet(), jeton, VALIDITE);
            }
        });
    }

    public void reinitialiser(String jeton, String nouveau) {
        String empreinte = empreinte(jeton);
        Long id = demandes.entrySet().stream()
                .filter(e -> e.getValue().empreinte().equals(empreinte)
                        && clock.instant().isBefore(e.getValue().creeeLe().plus(VALIDITE)))
                .map(Map.Entry::getKey).findFirst()
                .orElseThrow(() -> ApiException.badRequest(LIEN_INVALIDE));
        UserEntity u = users.findById(id).filter(UserEntity::isActive)
                .orElseThrow(() -> ApiException.badRequest(LIEN_INVALIDE));
        // Usage unique : si deux requêtes arrivent ensemble, une seule retire la demande.
        Demande demande = demandes.get(id);
        if (demande == null || !demande.empreinte().equals(empreinte) || !demandes.remove(id, demande)) {
            throw ApiException.badRequest(LIEN_INVALIDE);
        }
        enregistrer(u, nouveau, null);
        loginService.deverrouiller(u.getEmail());
    }

    public void changer(CurrentUser user, String jetonSession, String actuel, String nouveau) {
        LoginResult refus = loginService.verifier(user.email(), actuel).orElse(null);
        if (refus != null) {
            if (refus.status() == LoginResult.Status.ACCOUNT_LOCKED) {
                loginService.fermerSessions(user.email(), null);
                throw new ApiException(HttpStatus.LOCKED, refus.message());
            }
            throw ApiException.badRequest("Le mot de passe actuel est incorrect.");
        }
        if (actuel.equals(nouveau)) {
            throw ApiException.badRequest("Le nouveau mot de passe doit être différent de l'actuel.");
        }
        UserEntity u = users.findById(user.id()).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
        demandes.remove(u.getId());
        enregistrer(u, nouveau, jetonSession);
    }

    private void enregistrer(UserEntity u, String nouveau, String sessionAGarder) {
        u.setPasswordHash(hasher.hash(nouveau));
        users.save(u);
        loginService.fermerSessions(u.getEmail(), sessionAGarder);
        mailer.confirmerChangement(u.getEmail(), u.nomComplet());
    }

    private String nouveauJeton() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String empreinte(String jeton) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(jeton.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }
}
