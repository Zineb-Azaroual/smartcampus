package com.smartcampus.notification.event;

/** Demande étudiante de réservation d'équipement en attente de validation. */
public record EquipmentReservationRequestedEvent(
        Long reservationId,
        Long adminUserId,
        String requesterName,
        String equipmentName,
        int quantity,
        String slot
) {
}
