package com.smartcampus.room;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.room.RoomDtos.DepartementDto;
import com.smartcampus.room.RoomDtos.DepartementRequest;
import com.smartcampus.room.RoomDtos.OccupationDto;
import com.smartcampus.room.RoomDtos.SalleDto;
import com.smartcampus.room.RoomDtos.SalleRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
public class RoomController {

    private final RoomService service;

    public RoomController(RoomService service) {
        this.service = service;
    }

    @GetMapping("/api/departements")
    public List<DepartementDto> departements() {
        return service.departements();
    }

    @PostMapping("/api/departements")
    public ResponseEntity<DepartementDto> creerDepartement(CurrentUser user, @Valid @RequestBody DepartementRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creerDepartement(user, req.nom()));
    }

    @PutMapping("/api/departements/{id}")
    public DepartementDto renommerDepartement(CurrentUser user, @PathVariable Long id,
                                              @Valid @RequestBody DepartementRequest req) {
        return service.renommerDepartement(user, id, req.nom());
    }

    /** Ex. /api/salles?debut=2026-12-01T10:00&fin=2026-12-01T12:00&type=AMPHI&capaciteMin=100 */
    @GetMapping("/api/salles")
    public List<SalleDto> salles(@RequestParam(required = false) TypeSalle type,
                                 @RequestParam(required = false) Long departementId,
                                 @RequestParam(required = false) Integer capaciteMin,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime debut,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fin) {
        return service.salles(type, departementId, capaciteMin, debut, fin);
    }

    @GetMapping("/api/salles/{id}")
    public SalleDto salle(@PathVariable Long id) {
        return service.salle(id);
    }

    @PostMapping("/api/salles")
    public ResponseEntity<SalleDto> creerSalle(CurrentUser user, @Valid @RequestBody SalleRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creerSalle(user, req));
    }

    @PutMapping("/api/salles/{id}")
    public SalleDto modifierSalle(CurrentUser user, @PathVariable Long id, @Valid @RequestBody SalleRequest req) {
        return service.modifierSalle(user, id, req);
    }

    @GetMapping("/api/salles/{id}/occupation")
    public List<OccupationDto> occupation(@PathVariable Long id,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return service.occupation(id, jour);
    }

    /** Occupation de toutes les salles pour un jour, par identifiant de salle (salles sans créneau absentes). */
    @GetMapping("/api/salles/occupations")
    public Map<Long, List<OccupationDto>> occupations(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return service.occupations(jour);
    }
}
