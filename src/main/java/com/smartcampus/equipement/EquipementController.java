package com.smartcampus.equipement;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.equipement.EquipementDtos.ActifRequest;
import com.smartcampus.equipement.EquipementDtos.EquipementDto;
import com.smartcampus.equipement.EquipementDtos.EquipementRequest;
import com.smartcampus.equipement.EquipementDtos.OccupationEquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementRequest;
import com.smartcampus.reservation.ReservationDtos.AnnulationRequest;
import com.smartcampus.reservation.ReservationDtos.RefusRequest;
import com.smartcampus.reservation.StatutReservation;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
public class EquipementController {

    private final EquipementService service;

    public EquipementController(EquipementService service) {
        this.service = service;
    }

    // ---------------------------------------------------------------- catalogue

    @GetMapping("/api/equipements")
    public List<EquipementDto> lister(
            CurrentUser user,
            @RequestParam(required = false) CategorieEquipement categorie,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime debut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fin,
            @RequestParam(defaultValue = "false") boolean inclureInactifs) {
        return service.lister(categorie, debut, fin, inclureInactifs && user.is(com.smartcampus.auth.Role.ADMIN));
    }

    @GetMapping("/api/equipements/{id}")
    public EquipementDto consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    @GetMapping("/api/equipements/{id}/occupation")
    public List<OccupationEquipementDto> occupation(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return service.occupation(id, jour);
    }

    @PostMapping("/api/equipements")
    public ResponseEntity<EquipementDto> creer(CurrentUser user, @Valid @RequestBody EquipementRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(user, req));
    }

    @PutMapping("/api/equipements/{id}")
    public EquipementDto modifier(CurrentUser user, @PathVariable Long id, @Valid @RequestBody EquipementRequest req) {
        return service.modifier(user, id, req);
    }

    @PatchMapping("/api/equipements/{id}/actif")
    public EquipementDto changerActif(CurrentUser user, @PathVariable Long id, @Valid @RequestBody ActifRequest req) {
        return service.changerActif(user, id, req.actif());
    }

    // ---------------------------------------------------------------- réservations d'équipements

    @PostMapping("/api/reservations-equipements")
    public ResponseEntity<ReservationEquipementDto> reserver(
            CurrentUser user, @Valid @RequestBody ReservationEquipementRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.reserver(user, req));
    }

    @GetMapping("/api/reservations-equipements/mes")
    public List<ReservationEquipementDto> mes(CurrentUser user) {
        return service.mesReservations(user);
    }

    @GetMapping("/api/reservations-equipements/en-attente")
    public List<ReservationEquipementDto> enAttente(CurrentUser user) {
        return service.demandesEnAttente(user);
    }

    @GetMapping("/api/reservations-equipements")
    public List<ReservationEquipementDto> toutes(
            CurrentUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) StatutReservation statut) {
        return service.toutes(user, du, au, statut);
    }

    @PostMapping("/api/reservations-equipements/{id}/validation")
    public ReservationEquipementDto valider(CurrentUser user, @PathVariable Long id) {
        return service.valider(user, id);
    }

    @PostMapping("/api/reservations-equipements/{id}/refus")
    public ReservationEquipementDto refuser(CurrentUser user, @PathVariable Long id,
                                            @Valid @RequestBody RefusRequest req) {
        return service.refuser(user, id, req.raison());
    }

    @PostMapping("/api/reservations-equipements/{id}/annulation")
    public ReservationEquipementDto annuler(CurrentUser user, @PathVariable Long id,
                                              @Valid @RequestBody(required = false) AnnulationRequest req) {
        return service.annuler(user, id, req == null ? null : req.raison());
    }
}
