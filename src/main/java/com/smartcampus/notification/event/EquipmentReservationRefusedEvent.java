package com.smartcampus.notification.event;

/** Demande d'équipement refusée par l'administrateur ou par manque de stock après attribution concurrente. */
public record EquipmentReservationRefusedEvent(
        Long reservationId,
        Long userId,
        String equipmentName,
        int quantity,
        String slot,
        String reason
) {
}
