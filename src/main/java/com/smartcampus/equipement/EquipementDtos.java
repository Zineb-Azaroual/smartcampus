package com.smartcampus.equipement;

import com.smartcampus.reservation.StatutReservation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** Corps de requête et réponses de l'API Équipements. */
public final class EquipementDtos {

    private EquipementDtos() {
    }

    public record EquipementRequest(
            @NotBlank(message = "Indiquez le code de l'équipement.")
            @Size(max = 50, message = "Le code ne doit pas dépasser 50 caractères.") String code,
            @NotBlank(message = "Indiquez le nom de l'équipement.")
            @Size(max = 120, message = "Le nom ne doit pas dépasser 120 caractères.") String nom,
            @NotNull(message = "Choisissez une catégorie d'équipement.") CategorieEquipement categorie,
            @NotNull(message = "Indiquez la quantité totale.")
            @Min(value = 1, message = "La quantité totale doit être d'au moins 1.")
            @Max(value = 5000, message = "La quantité totale ne peut pas dépasser 5000.") Integer quantiteTotale,
            @Size(max = 500, message = "La description ne doit pas dépasser 500 caractères.") String description) {
    }

    public record ActifRequest(@NotNull(message = "Indiquez si l'équipement doit être actif.") Boolean actif) {
    }

    public record ReservationEquipementRequest(
            @NotNull(message = "Choisissez un équipement.") Long equipementId,
            @NotNull(message = "Indiquez la quantité souhaitée.")
            @Min(value = 1, message = "La quantité doit être d'au moins 1.")
            @Max(value = 5000, message = "La quantité ne peut pas dépasser 5000.") Integer quantite,
            @NotNull(message = "Indiquez le début du créneau.") LocalDateTime debut,
            @NotNull(message = "Indiquez la fin du créneau.") LocalDateTime fin,
            @NotBlank(message = "Indiquez le motif de la réservation.")
            @Size(max = 500, message = "Le motif ne doit pas dépasser 500 caractères.") String motif) {
    }

    public record EquipementDto(
            Long id,
            String code,
            String nom,
            CategorieEquipement categorie,
            String categorieLibelle,
            int quantiteTotale,
            String description,
            boolean actif,
            Integer quantiteDisponible,
            Boolean disponible,
            int demandesEnAttente) {

        public static EquipementDto of(Equipement e) {
            return new EquipementDto(e.getId(), e.getCode(), e.getNom(), e.getCategorie(),
                    e.getCategorie().libelle(), e.getQuantiteTotale(), e.getDescription(), e.isActif(),
                    null, null, 0);
        }

        public static EquipementDto of(Equipement e, int quantiteDisponible, int demandesEnAttente) {
            boolean dispo = e.isActif() && quantiteDisponible > 0;
            return new EquipementDto(e.getId(), e.getCode(), e.getNom(), e.getCategorie(),
                    e.getCategorie().libelle(), e.getQuantiteTotale(), e.getDescription(), e.isActif(),
                    quantiteDisponible, dispo, demandesEnAttente);
        }
    }

    public record ReservationEquipementDto(
            Long id,
            Long equipementId,
            String equipementCode,
            String equipementNom,
            CategorieEquipement categorie,
            int quantite,
            LocalDateTime debut,
            LocalDateTime fin,
            String motif,
            StatutReservation statut,
            String raisonRefus,
            String raisonAnnulation,
            Long demandeurId,
            String demandeurNom,
            LocalDateTime creeLe) {

        public static ReservationEquipementDto of(ReservationEquipement r) {
            return new ReservationEquipementDto(
                    r.getId(), r.getEquipement().getId(), r.getEquipement().getCode(),
                    r.getEquipement().getNom(), r.getEquipement().getCategorie(), r.getQuantite(),
                    r.getDebut(), r.getFin(), r.getMotif(), r.getStatut(),
                    r.getRaisonRefus(), r.getRaisonAnnulation(),
                    r.getDemandeur().getId(), r.getDemandeur().nomComplet(), r.getCreeLe());
        }
    }

    public record OccupationEquipementDto(
            LocalDateTime debut,
            LocalDateTime fin,
            int quantite,
            StatutReservation statut) {
    }
}
