package com.smartcampus.notification.event;

/** RG5 : l'administrateur a refusé la demande d'un étudiant, avec une raison. */
public record ReservationRefusedEvent(
        Long reservationId,
        Long userId,
        String roomName,
        String slot,
        String reason
) {}
