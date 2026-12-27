package com.smartcampus.notification.event;

/** Réservation d'équipement confirmée (professeur immédiatement ou validation admin). */
public record EquipmentReservationConfirmedEvent(
        Long reservationId,
        Long userId,
        String equipmentName,
        int quantity,
        String slot
) {
}
