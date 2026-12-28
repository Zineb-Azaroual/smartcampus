package com.smartcampus.motdepasse;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** /oubli et /reinitialisation sont publics (voir WebConfig) ; /changement exige une session. */
@RestController
@RequestMapping("/api/mot-de-passe")
public class MotDePasseController {

    private static final String REGLE = "Le mot de passe doit faire entre 8 et 128 caractères.";

    public record OubliRequest(
            @NotBlank(message = "Indiquez votre e-mail.") @Email(message = "Le format de l'e-mail est invalide.")
            @Size(max = 200, message = "L'e-mail est trop long.") String email) {
    }

    public record ReinitialisationRequest(
            @NotBlank(message = "Ce lien est incomplet. Ouvrez-le depuis l'e-mail reçu.")
            @Size(max = 100, message = "Ce lien n'est pas valable.") String jeton,
            @NotNull(message = REGLE) @Size(min = 8, max = 128, message = REGLE) String nouveau) {
    }

    public record ChangementRequest(
            @NotBlank(message = "Indiquez votre mot de passe actuel.")
            @Size(max = 128, message = "Le mot de passe actuel est incorrect.") String actuel,
            @NotNull(message = REGLE) @Size(min = 8, max = 128, message = REGLE) String nouveau) {
    }

    private final MotDePasseService service;

    public MotDePasseController(MotDePasseService service) {
        this.service = service;
    }

    @PostMapping("/oubli")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void oubli(@Valid @RequestBody OubliRequest req) {
        service.demanderLien(req.email());
    }

    @PostMapping("/reinitialisation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reinitialiser(@Valid @RequestBody ReinitialisationRequest req) {
        service.reinitialiser(req.jeton(), req.nouveau());
    }

    @PostMapping("/changement")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changer(CurrentUser user, @RequestHeader("Authorization") String authorization,
                        @Valid @RequestBody ChangementRequest req) {
        service.changer(user, CurrentUserService.bearer(authorization), req.actuel(), req.nouveau());
    }
}
