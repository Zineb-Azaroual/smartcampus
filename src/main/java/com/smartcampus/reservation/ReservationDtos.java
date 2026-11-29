package com.smartcampus.reservation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Corps de requête et réponses de l'API Réservation. */
public final class ReservationDtos {

    private ReservationDtos() {
    }

    public record ReservationRequest(
            @NotNull(message = "Choisissez une salle.") Long salleId,
            @NotNull(message = "Indiquez le début du créneau.") LocalDateTime debut,
            @NotNull(message = "Indiquez la fin du créneau.") LocalDateTime fin,
            @NotNull(message = "Indiquez le type : COURS ou EVENEMENT.") TypeReservation type,
            @NotBlank(message = "Indiquez le motif de la réservation.")
            @Size(max = 500, message = "Le motif ne doit pas dépasser 500 caractères.") String motif,
            @Size(max = 50, message = "Le groupe ne doit pas dépasser 50 caractères.") String groupe) {
    }

    public record AnnulationRequest(
            @Size(max = 500, message = "La raison ne doit pas dépasser 500 caractères.") String raison) {
    }

    public record RefusRequest(
            @NotBlank(message = "Indiquez la raison du refus.")
            @Size(max = 500, message = "La raison ne doit pas dépasser 500 caractères.") String raison) {
    }

    public record ChangementSalleRequest(@NotNull(message = "Choisissez la nouvelle salle.") Long salleId) {
    }

    public record AlerteRequest(
            @NotNull(message = "Indiquez le début du créneau.") LocalDateTime debut,
            @NotNull(message = "Indiquez la fin du créneau.") LocalDateTime fin) {
    }

    public record ReservationDto(
            Long id,
            Long salleId,
            String salleCode,
            LocalDateTime debut,
            LocalDateTime fin,
            String motif,
            TypeReservation type,
            StatutReservation statut,
            String raisonRefus,
            String raisonAnnulation,
            String groupe,
            Long demandeurId,
            String demandeurNom,
            LocalDateTime creeLe) {

        public static ReservationDto of(Reservation r) {
            return new ReservationDto(r.getId(), r.getSalle().getId(), r.getSalle().getCode(),
                    r.getDebut(), r.getFin(), r.getMotif(), r.getType(), r.getStatut(),
                    r.getRaisonRefus(), r.getRaisonAnnulation(), r.getGroupe(),
                    r.getDemandeur().getId(), r.getDemandeur().nomComplet(), r.getCreeLe());
        }
    }

    public record EmploiDuTempsDto(LocalDate lundi, List<ReservationDto> creneaux) {
    }

    public record ProchainCoursDto(ReservationDto cours) {
    }

    public record AlerteDto(Long id, Long salleId, String salleCode, LocalDateTime debut, LocalDateTime fin) {

        public static AlerteDto of(AlerteDisponibilite a) {
            return new AlerteDto(a.getId(), a.getSalle().getId(), a.getSalle().getCode(), a.getDebut(), a.getFin());
        }
    }
}
