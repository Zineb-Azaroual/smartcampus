package com.smartcampus.notification.event;

/**
 * NT-05 : une salle surveillée par un utilisateur vient de se libérer sur le créneau qui l'intéresse.
 * userId = l'abonné à prévenir (avant : utilisateur 1 codé en dur).
 */
public record RoomBecameAvailableEvent(
        Long roomId,
        String roomName,
        String availableFrom,
        Long userId
) {}
