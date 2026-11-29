package com.smartcampus.notification.event;

/** Un étudiant a demandé une salle : l'administrateur userId doit traiter la demande. */
public record ReservationRequestedEvent(
        Long reservationId,
        Long userId,
        String requesterName,
        String roomName,
        String slot
) {}
