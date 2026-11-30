package com.smartcampus.reservation;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.reservation.ReservationDtos.AlerteDto;
import com.smartcampus.reservation.ReservationDtos.AlerteRequest;
import com.smartcampus.reservation.ReservationDtos.AnnulationRequest;
import com.smartcampus.reservation.ReservationDtos.ChangementSalleRequest;
import com.smartcampus.reservation.ReservationDtos.EmploiDuTempsDto;
import com.smartcampus.reservation.ReservationDtos.ProchainCoursDto;
import com.smartcampus.reservation.ReservationDtos.RefusRequest;
import com.smartcampus.reservation.ReservationDtos.ReservationDto;
import com.smartcampus.reservation.ReservationDtos.ReservationRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
public class ReservationController {

    private final ReservationService service;
    private final Clock clock;

    public ReservationController(ReservationService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @PostMapping("/api/reservations")
    public ResponseEntity<ReservationDto> reserver(CurrentUser user, @Valid @RequestBody ReservationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.reserver(user, req));
    }

    @GetMapping("/api/reservations/mes")
    public List<ReservationDto> mes(CurrentUser user) {
        return service.mesReservations(user);
    }

    @GetMapping("/api/reservations/en-attente")
    public List<ReservationDto> enAttente(CurrentUser user) {
        return service.demandesEnAttente(user);
    }

    @GetMapping("/api/reservations")
    public List<ReservationDto> toutes(CurrentUser user,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                       @RequestParam(required = false) StatutReservation statut) {
        return service.toutes(user, du, au, statut);
    }

    @PostMapping("/api/reservations/{id}/annulation")
    public ReservationDto annuler(CurrentUser user, @PathVariable Long id,
                                  @Valid @RequestBody(required = false) AnnulationRequest req) {
        return service.annuler(user, id, req == null ? null : req.raison());
    }

    @PostMapping("/api/reservations/{id}/validation")
    public ReservationDto valider(CurrentUser user, @PathVariable Long id) {
        return service.valider(user, id);
    }

    @PostMapping("/api/reservations/{id}/refus")
    public ReservationDto refuser(CurrentUser user, @PathVariable Long id, @Valid @RequestBody RefusRequest req) {
        return service.refuser(user, id, req.raison());
    }

    @PostMapping("/api/reservations/{id}/changement-salle")
    public ReservationDto changerSalle(CurrentUser user, @PathVariable Long id,
                                       @Valid @RequestBody ChangementSalleRequest req) {
        return service.changerSalle(user, id, req.salleId());
    }

    @GetMapping("/api/emploi-du-temps")
    public EmploiDuTempsDto emploiDuTemps(CurrentUser user,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semaine) {
        return service.emploiDuTemps(user, semaine == null ? LocalDate.now(clock) : semaine);
    }

    @GetMapping("/api/emploi-du-temps/prochain-cours")
    public ProchainCoursDto prochainCours(CurrentUser user) {
        return new ProchainCoursDto(service.prochainCours(user).orElse(null));
    }

    @PostMapping("/api/salles/{salleId}/alertes")
    public ResponseEntity<AlerteDto> creerAlerte(CurrentUser user, @PathVariable Long salleId,
                                                 @Valid @RequestBody AlerteRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creerAlerte(user, salleId, req));
    }

    @GetMapping("/api/alertes/mes")
    public List<AlerteDto> mesAlertes(CurrentUser user) {
        return service.mesAlertes(user);
    }

    @DeleteMapping("/api/alertes/{id}")
    public ResponseEntity<Void> supprimerAlerte(CurrentUser user, @PathVariable Long id) {
        service.supprimerAlerte(user, id);
        return ResponseEntity.noContent().build();
    }
}
