package com.smartcampus.user;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.Role;
import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/** UC10 : gérer les utilisateurs (administrateur uniquement). */
@Service
public class UserAdminService {

    public record UtilisateurDto(Long id, String email, String prenom, String nom, Role role, String groupe,
                                 boolean actif) {
        static UtilisateurDto of(UserEntity u) {
            return new UtilisateurDto(u.getId(), u.getEmail(), u.getPrenom(), u.getNom(),
                    Role.valueOf(u.getRole()), u.getGroupe(), u.isActive());
        }
    }

    public record CreationRequest(
            @NotBlank(message = "Indiquez l'e-mail.") @Email(message = "Le format de l'e-mail est invalide.")
            @Size(max = 200, message = "L'e-mail est trop long.") String email,
            @NotBlank(message = "Indiquez le prénom.") @Size(max = 100, message = "Le prénom est trop long.") String prenom,
            @NotBlank(message = "Indiquez le nom.") @Size(max = 100, message = "Le nom est trop long.") String nom,
            @NotNull(message = "Choisissez le rôle.") Role role,
            @Size(max = 50, message = "Le groupe ne doit pas dépasser 50 caractères.") String groupe,
            @NotBlank(message = "Indiquez un mot de passe provisoire.")
            @Size(min = 8, max = 128, message = "Le mot de passe doit faire au moins 8 caractères.") String motDePasse) {
    }

    private final SpringDataUserRepository users;
    private final LoginService loginService;

    public UserAdminService(SpringDataUserRepository users, LoginService loginService) {
        this.users = users;
        this.loginService = loginService;
    }

    @Transactional(readOnly = true)
    public List<UtilisateurDto> lister(CurrentUser admin) {
        admin.require(Role.ADMIN);
        return users.findAllByOrderByRoleAscNomAscPrenomAsc().stream().map(UtilisateurDto::of).toList();
    }

    @Transactional
    public UtilisateurDto creer(CurrentUser admin, CreationRequest req) {
        admin.require(Role.ADMIN);
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmail(email).isPresent()) {
            throw ApiException.conflict("Un compte existe déjà avec cet e-mail.");
        }
        String groupe = req.groupe() == null || req.groupe().isBlank() ? null : req.groupe().trim();
        if (req.role() == Role.STUDENT && groupe == null) {
            throw ApiException.badRequest("Indiquez le groupe de l'étudiant (il sert à son emploi du temps).");
        }
        if (req.role() != Role.STUDENT) {
            groupe = null;
        }
        loginService.register(email, req.motDePasse(), req.role().name());
        UserEntity u = users.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Compte non enregistré : " + email));
        u.setIdentite(req.prenom().trim(), req.nom().trim(), groupe);
        return UtilisateurDto.of(u);
    }

    /** Un compte désactivé ne peut plus se connecter et perd immédiatement ses sessions ouvertes. */
    @Transactional
    public UtilisateurDto changerActif(CurrentUser admin, Long id, boolean actif) {
        admin.require(Role.ADMIN);
        if (admin.id().equals(id) && !actif) {
            throw ApiException.badRequest("Vous ne pouvez pas désactiver votre propre compte.");
        }
        UserEntity u = users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
        u.setActive(actif);
        return UtilisateurDto.of(u);
    }
}
