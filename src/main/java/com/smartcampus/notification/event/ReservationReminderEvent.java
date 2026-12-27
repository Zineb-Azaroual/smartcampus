package com.smartcampus.notification.event;

/** NT-02 : la réservation commence bientôt. */
public record ReservationReminderEvent(
        Long reservationId,
        Long userId,
        String roomName,
        String slot
) {}
