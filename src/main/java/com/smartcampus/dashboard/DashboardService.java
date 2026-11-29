package com.smartcampus.dashboard;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.common.ApiException;
import com.smartcampus.dashboard.DashboardDtos.Chiffres;
import com.smartcampus.dashboard.DashboardDtos.DashboardDto;
import com.smartcampus.dashboard.DashboardDtos.Heatmap;
import com.smartcampus.dashboard.DashboardDtos.JourStat;
import com.smartcampus.dashboard.DashboardDtos.SalleStat;
import com.smartcampus.reservation.Reservation;
import com.smartcampus.reservation.ReservationRepository;
import com.smartcampus.reservation.StatutReservation;
import com.smartcampus.room.Salle;
import com.smartcampus.room.SalleRepository;
import com.smartcampus.room.TypeSalle;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * F3 : indicateurs d'occupation pour l'administration.
 * Taux d'occupation = heures réservées (CONFIRMEE) pendant les heures d'ouverture / heures d'ouverture.
 */
@Service
public class DashboardService {

    static final int PERIODE_MAX_JOURS = 366;
    private static final String[] JOURS = {"Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"};

    private final SalleRepository salles;
    private final ReservationRepository reservations;
    private final LocalTime ouverture;
    private final LocalTime fermeture;
    private final Set<DayOfWeek> joursOuverts;
    private final double seuil;

    public DashboardService(SalleRepository salles, ReservationRepository reservations,
                            @Value("${smartcampus.campus.ouverture:08:00}") String ouverture,
                            @Value("${smartcampus.campus.fermeture:18:00}") String fermeture,
                            @Value("${smartcampus.campus.jours-ouverts:MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY}")
                            String joursOuverts,
                            @Value("${smartcampus.dashboard.seuil-sous-utilisation:0.10}") double seuil) {
        this.salles = salles;
        this.reservations = reservations;
        this.ouverture = LocalTime.parse(ouverture.trim());
        this.fermeture = LocalTime.parse(fermeture.trim());
        if (!this.fermeture.isAfter(this.ouverture)) {
            throw new IllegalStateException("smartcampus.campus.fermeture doit être après l'ouverture");
        }
        this.joursOuverts = Arrays.stream(joursOuverts.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .map(DayOfWeek::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
        if (this.joursOuverts.isEmpty()) {
            throw new IllegalStateException("smartcampus.campus.jours-ouverts est vide");
        }
        this.seuil = seuil;
    }

    @Transactional(readOnly = true)
    public DashboardDto calculer(CurrentUser admin, LocalDate du, LocalDate au, Long departementId, TypeSalle type) {
        admin.require(Role.ADMIN);
        if (au.isBefore(du)) {
            throw ApiException.badRequest("La date de fin doit être après la date de début.");
        }
        if (du.plusDays(PERIODE_MAX_JOURS).isBefore(au)) {
            throw ApiException.badRequest("Choisissez une période d'un an au plus.");
        }

        List<Salle> perimetre = salles.findAllByOrderByCodeAsc().stream()
                .filter(s -> type == null || s.getType() == type)
                .filter(s -> departementId == null
                        || (s.getDepartement() != null && s.getDepartement().getId().equals(departementId)))
                .toList();
        Set<Long> ids = perimetre.stream().map(Salle::getId).collect(Collectors.toSet());

        LocalDateTime debutPeriode = du.atStartOfDay();
        LocalDateTime finPeriode = au.plusDays(1).atStartOfDay();
        List<Reservation> liste = reservations.findSurPeriode(debutPeriode, finPeriode,
                        EnumSet.allOf(StatutReservation.class)).stream()
                .filter(r -> ids.contains(r.getSalle().getId()))
                .toList();

        // Jours ouverts de la période, et combien de fois chaque jour de semaine apparaît
        List<LocalDate> jours = du.datesUntil(au.plusDays(1)).toList();
        List<DayOfWeek> colonnesJours = joursOuverts.stream().sorted().toList();
        Map<DayOfWeek, Integer> occurrences = new EnumMap<>(DayOfWeek.class);
        jours.stream().filter(d -> joursOuverts.contains(d.getDayOfWeek()))
                .forEach(d -> occurrences.merge(d.getDayOfWeek(), 1, Integer::sum));
        long joursOuvertsPeriode = occurrences.values().stream().mapToLong(Integer::longValue).sum();

        List<LocalTime> heures = new ArrayList<>();
        for (LocalTime h = ouverture; h.isBefore(fermeture); h = h.plusHours(1)) {
            heures.add(h);
            if (h.plusHours(1).isBefore(h)) {
                break; // passage de minuit
            }
        }
        double minutesParJour = Duration.between(ouverture, fermeture).toMinutes();

        Map<Long, Double> minutesParSalle = new HashMap<>();
        double[][] minutesCellule = new double[colonnesJours.size()][heures.size()];

        for (Reservation r : liste) {
            if (r.getStatut() != StatutReservation.CONFIRMEE) {
                continue;
            }
            LocalDate premier = max(r.getDebut().toLocalDate(), du);
            LocalDate dernier = min(r.getFin().toLocalDate(), au);
            for (LocalDate d = premier; !d.isAfter(dernier); d = d.plusDays(1)) {
                int ligne = colonnesJours.indexOf(d.getDayOfWeek());
                if (ligne < 0) {
                    continue;
                }
                double total = chevauchement(r, d.atTime(ouverture), d.atTime(fermeture));
                if (total <= 0) {
                    continue;
                }
                minutesParSalle.merge(r.getSalle().getId(), total, Double::sum);
                for (int c = 0; c < heures.size(); c++) {
                    LocalTime h = heures.get(c);
                    LocalTime finCase = c + 1 < heures.size() ? heures.get(c + 1) : fermeture;
                    minutesCellule[ligne][c] += chevauchement(r, d.atTime(h), d.atTime(finCase));
                }
            }
        }

        // Taux par salle
        double capaciteSalleMinutes = joursOuvertsPeriode * minutesParJour;
        List<SalleStat> stats = perimetre.stream()
                .map(s -> {
                    double minutes = minutesParSalle.getOrDefault(s.getId(), 0.0);
                    double taux = capaciteSalleMinutes == 0 ? 0 : minutes / capaciteSalleMinutes;
                    return new SalleStat(s.getId(), s.getCode(), s.getType(),
                            s.getDepartement() == null ? null : s.getDepartement().getNom(),
                            arrondi(minutes / 60.0, 1), arrondi(taux, 3));
                })
                .toList();
        List<SalleStat> top = stats.stream().filter(s -> s.heures() > 0)
                .sorted(Comparator.comparingDouble(SalleStat::heures).reversed().thenComparing(SalleStat::code))
                .limit(10).toList();
        List<SalleStat> sousUtilisees = stats.stream().filter(s -> s.taux() < seuil)
                .sorted(Comparator.comparingDouble(SalleStat::taux).thenComparing(SalleStat::code)).toList();

        // Carte de chaleur
        double[][] taux = new double[colonnesJours.size()][heures.size()];
        for (int l = 0; l < colonnesJours.size(); l++) {
            int n = occurrences.getOrDefault(colonnesJours.get(l), 0);
            for (int c = 0; c < heures.size(); c++) {
                LocalTime h = heures.get(c);
                LocalTime finCase = c + 1 < heures.size() ? heures.get(c + 1) : fermeture;
                double capacite = (double) perimetre.size() * n * Duration.between(h, finCase).toMinutes();
                taux[l][c] = capacite == 0 ? 0 : arrondi(minutesCellule[l][c] / capacite, 3);
            }
        }
        Heatmap heatmap = new Heatmap(
                colonnesJours.stream().map(d -> JOURS[d.getValue() - 1]).toList(),
                heures.stream().map(LocalTime::toString).toList(),
                taux);

        // Chiffres clés et courbe, sur les réservations qui commencent dans la période
        List<Reservation> commencees = liste.stream()
                .filter(r -> !r.getDebut().isBefore(debutPeriode) && r.getDebut().isBefore(finPeriode))
                .toList();
        Map<LocalDate, long[]> parDate = new HashMap<>();
        for (Reservation r : commencees) {
            parDate.computeIfAbsent(r.getDebut().toLocalDate(), d -> new long[4])[r.getStatut().ordinal()]++;
        }
        List<JourStat> parJour = jours.stream().map(d -> {
            long[] c = parDate.getOrDefault(d, new long[4]);
            return new JourStat(d, c[StatutReservation.CONFIRMEE.ordinal()], c[StatutReservation.EN_ATTENTE.ordinal()],
                    c[StatutReservation.REFUSEE.ordinal()], c[StatutReservation.ANNULEE.ordinal()]);
        }).toList();

        double minutesTotales = minutesParSalle.values().stream().mapToDouble(Double::doubleValue).sum();
        double capaciteTotale = capaciteSalleMinutes * perimetre.size();
        Chiffres chiffres = new Chiffres(
                commencees.size(),
                compter(commencees, StatutReservation.CONFIRMEE),
                compter(commencees, StatutReservation.EN_ATTENTE),
                compter(commencees, StatutReservation.REFUSEE),
                compter(commencees, StatutReservation.ANNULEE),
                arrondi(minutesTotales / 60.0, 1),
                capaciteTotale == 0 ? 0 : arrondi(minutesTotales / capaciteTotale, 3));

        return new DashboardDto(du, au, ouverture.toString(), fermeture.toString(), seuil, perimetre.size(),
                chiffres, stats, top, sousUtilisees, heatmap, parJour);
    }

    /** DB-06 : export CSV (séparateur « ; », lisible par Excel en français). */
    public String exporterCsv(DashboardDto d) {
        StringBuilder csv = new StringBuilder("﻿"); // BOM UTF-8 pour Excel
        csv.append("Période;").append(d.du()).append(" au ").append(d.au()).append('\n');
        csv.append("Heures d'ouverture;").append(d.ouverture()).append(" - ").append(d.fermeture()).append("\n\n");
        csv.append("Salle;Type;Département;Heures confirmées;Taux d'occupation (%)\n");
        for (SalleStat s : d.salles()) {
            csv.append(cellule(s.code())).append(';').append(s.type()).append(';')
                    .append(cellule(s.departement() == null ? "" : s.departement())).append(';')
                    .append(decimal(s.heures())).append(';').append(decimal(s.taux() * 100)).append('\n');
        }
        csv.append("\nDate;Confirmées;En attente;Refusées;Annulées\n");
        for (JourStat j : d.parJour()) {
            csv.append(j.date()).append(';').append(j.confirmees()).append(';').append(j.enAttente()).append(';')
                    .append(j.refusees()).append(';').append(j.annulees()).append('\n');
        }
        return csv.toString();
    }

    private static double chevauchement(Reservation r, LocalDateTime debut, LocalDateTime fin) {
        LocalDateTime a = r.getDebut().isAfter(debut) ? r.getDebut() : debut;
        LocalDateTime b = r.getFin().isBefore(fin) ? r.getFin() : fin;
        return b.isAfter(a) ? Duration.between(a, b).toMinutes() : 0;
    }

    private static long compter(List<Reservation> liste, StatutReservation statut) {
        return liste.stream().filter(r -> r.getStatut() == statut).count();
    }

    private static double arrondi(double valeur, int decimales) {
        double f = Math.pow(10, decimales);
        return Math.round(valeur * f) / f;
    }

    private static String decimal(double valeur) {
        return String.valueOf(arrondi(valeur, 1)).replace('.', ',');
    }

    /** Échappe une cellule CSV et neutralise les formules (=, +, -, @) à l'ouverture dans Excel. */
    private static String cellule(String valeur) {
        String v = valeur;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
