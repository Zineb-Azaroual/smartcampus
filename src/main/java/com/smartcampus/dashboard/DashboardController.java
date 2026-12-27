package com.smartcampus.dashboard;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.dashboard.DashboardDtos.DashboardDto;
import com.smartcampus.room.TypeSalle;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;

/** Réservé au rôle ADMIN (vérifié dans DashboardService). */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService service;
    private final Clock clock;

    public DashboardController(DashboardService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** Par défaut : les 4 dernières semaines jusqu'à aujourd'hui. */
    @GetMapping
    public DashboardDto dashboard(CurrentUser user,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                  @RequestParam(required = false) Long departementId,
                                  @RequestParam(required = false) TypeSalle type) {
        LocalDate fin = au == null ? LocalDate.now(clock) : au;
        LocalDate debut = du == null ? fin.minusDays(27) : du;
        return service.calculer(user, debut, fin, departementId, type);
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> export(CurrentUser user,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                         @RequestParam(required = false) Long departementId,
                                         @RequestParam(required = false) TypeSalle type) {
        DashboardDto d = dashboard(user, du, au, departementId, type);
        byte[] csv = service.exporterCsv(d).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"smartcampus-occupation-" + d.du() + "-" + d.au() + ".csv\"")
                .body(csv);
    }
}
