package com.smartcampus.notification.event;

/** Réservation d'équipement annulée (par l'administrateur ou le demandeur). */
public record EquipmentReservationCancelledEvent(
        Long reservationId,
        Long userId,
        String equipmentName,
        int quantity,
        String slot,
        String reason
) {
}
