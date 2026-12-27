package com.smartcampus.room;

import com.smartcampus.reservation.StatutReservation;
import com.smartcampus.reservation.TypeReservation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class RoomDtos {

    private RoomDtos() {
    }

    public record DepartementRequest(
            @NotBlank(message = "Indiquez le nom du département.")
            @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères.") String nom) {
    }

    public record DepartementDto(Long id, String nom) {
        public static DepartementDto of(Departement d) {
            return new DepartementDto(d.getId(), d.getNom());
        }
    }

    public record SalleRequest(
            @NotBlank(message = "Indiquez le code de la salle.")
            @Size(max = 50, message = "Le code ne doit pas dépasser 50 caractères.") String code,
            @NotNull(message = "Indiquez le type de salle.") TypeSalle type,
            @NotNull(message = "Indiquez la capacité.")
            @Min(value = 1, message = "La capacité doit être d'au moins 1 place.")
            @Max(value = 2000, message = "La capacité ne doit pas dépasser 2000 places.") Integer capacite,
            Long departementId) {
    }

    /** disponible : null si aucun créneau n'a été demandé. */
    public record SalleDto(Long id, String code, TypeSalle type, int capacite, Long departementId,
                           String departementNom, Boolean disponible, Integer demandesEnAttente) {

        public static SalleDto of(Salle s) {
            return of(s, null, null);
        }

        public static SalleDto of(Salle s, Boolean disponible, Integer demandesEnAttente) {
            Departement d = s.getDepartement();
            return new SalleDto(s.getId(), s.getCode(), s.getType(), s.getCapacite(),
                    d == null ? null : d.getId(), d == null ? null : d.getNom(), disponible, demandesEnAttente);
        }
    }

    /** Occupation d'une salle : on montre le créneau et le type, pas qui ni pourquoi. */
    public record OccupationDto(LocalDateTime debut, LocalDateTime fin, TypeReservation type, StatutReservation statut) {
    }
}
