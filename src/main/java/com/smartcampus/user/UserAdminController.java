package com.smartcampus.user;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.user.UserAdminService.CreationRequest;
import com.smartcampus.user.UserAdminService.UtilisateurDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/utilisateurs")
public class UserAdminController {

    public record ActifRequest(@NotNull(message = "Indiquez actif : true ou false.") Boolean actif) {
    }

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @GetMapping
    public List<UtilisateurDto> lister(CurrentUser user) {
        return service.lister(user);
    }

    @PostMapping
    public ResponseEntity<UtilisateurDto> creer(CurrentUser user, @Valid @RequestBody CreationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(user, req));
    }

    @PatchMapping("/{id}/actif")
    public UtilisateurDto changerActif(CurrentUser user, @PathVariable Long id, @Valid @RequestBody ActifRequest req) {
        return service.changerActif(user, id, req.actif());
    }
}
