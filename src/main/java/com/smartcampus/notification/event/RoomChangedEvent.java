package com.smartcampus.notification.event;

/** NT-04 : la réservation a été déplacée dans une autre salle. */
public record RoomChangedEvent(
        Long reservationId,
        Long userId,
        String oldRoomName,
        String newRoomName,
        String slot
) {}
