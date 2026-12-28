package com.smartcampus.ai;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Contextes minimaux envoyés au service IA pour une requête donnée.
 * Aucun identifiant interne, e-mail, nom d'utilisateur, motif, raison de refus
 * ou description libre n'est inclus. Les champs nuls sont omis.
 */
public final class AiContextDtos {

    private AiContextDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChatContext(
            String intent,
            @JsonProperty("generated_at") LocalDateTime generatedAt,
            Object data) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NextCourseData(
            String salleCode,
            LocalDateTime debut,
            LocalDateTime fin,
            String type,
            String statut,
            String groupe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RoomAvailabilityData(
            LocalDateTime debut,
            LocalDateTime fin,
            String typeFiltre,
            String departementNom,
            Integer capaciteMin,
            List<RoomSummary> salles) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RoomSummary(
            String code,
            String type,
            int capacite,
            String departementNom,
            boolean disponible) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EquipmentAvailabilityData(
            LocalDateTime debut,
            LocalDateTime fin,
            String categorieFiltre,
            String recherche,
            List<EquipmentSummary> equipements) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EquipmentSummary(
            String code,
            String nom,
            String categorieLibelle,
            int quantiteTotale,
            Integer quantiteDisponible,
            Boolean disponible) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MyReservationsData(
            List<RoomReservationSummary> reservationsSalle,
            List<EquipmentReservationSummary> reservationsEquipement) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RoomReservationSummary(
            String salleCode,
            LocalDateTime debut,
            LocalDateTime fin,
            String type,
            String statut,
            String groupe) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EquipmentReservationSummary(
            String equipementCode,
            String equipementNom,
            int quantite,
            LocalDateTime debut,
            LocalDateTime fin,
            String statut) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimetableData(
            LocalDate lundi,
            List<TimetableEntry> creneaux) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimetableEntry(
            String salleCode,
            LocalDateTime debut,
            LocalDateTime fin,
            String type,
            String statut,
            String groupe) {
    }
}
