package com.smartcampus.notification.web.dto;

import com.smartcampus.notification.domain.Notification;
import com.smartcampus.notification.domain.NotificationStatus;
import com.smartcampus.notification.domain.NotificationType;

import java.time.LocalDateTime;

public record NotificationDto(
        Long id,
        Long userId,
        Long reservationId,
        NotificationType type,
        NotificationStatus status,
        String message,
        LocalDateTime createdAt,
        LocalDateTime sentAt,
        boolean lu
) {
    public static NotificationDto of(Notification n) {
        return new NotificationDto(
                n.getId(), n.getUserId(), n.getReservationId(),
                n.getType(), n.getStatus(), n.getMessage(),
                n.getCreatedAt(), n.getSentAt(), n.isLu());
    }
}
