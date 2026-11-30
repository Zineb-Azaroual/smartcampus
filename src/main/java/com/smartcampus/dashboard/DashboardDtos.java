package com.smartcampus.dashboard;

import com.smartcampus.room.TypeSalle;

import java.time.LocalDate;
import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record DashboardDto(
            LocalDate du,
            LocalDate au,
            String ouverture,
            String fermeture,
            double seuilSousUtilisation,
            int nombreSalles,
            Chiffres chiffres,
            List<SalleStat> salles,
            List<SalleStat> topSalles,
            List<SalleStat> sousUtilisees,
            Heatmap heatmap,
            List<JourStat> parJour) {
    }

    /** DB-03 : chiffres clés. tauxMoyen entre 0 et 1. */
    public record Chiffres(long total, long confirmees, long enAttente, long refusees, long annulees,
                           double heuresConfirmees, double tauxMoyen) {
    }

    /** DB-01 / DB-04 : heures confirmées et taux d'occupation (0 à 1) d'une salle. */
    public record SalleStat(Long salleId, String code, TypeSalle type, String departement, double heures,
                            double taux) {
    }

    /** DB-02 : taux[jour][heure], entre 0 et 1. */
    public record Heatmap(List<String> jours, List<String> heures, double[][] taux) {
    }

    /** DB-03 : réservations par jour de début, par statut. */
    public record JourStat(LocalDate date, long confirmees, long enAttente, long refusees, long annulees) {
    }
}
