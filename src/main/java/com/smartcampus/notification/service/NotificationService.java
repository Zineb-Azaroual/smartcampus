package com.smartcampus.notification.service;

import com.smartcampus.notification.domain.Notification;
import com.smartcampus.notification.domain.NotificationType;

import java.util.List;

public interface NotificationService {
    Notification createAndSend(Long userId, Long reservationId, NotificationType type, String message);

    List<Notification> findForUser(Long userId);

    /** NT-06 : les 50 plus récentes de l'utilisateur. */
    List<Notification> latestForUser(Long userId);

    /** Marque comme lue une notification de l'utilisateur ; false si elle n'est pas à lui. */
    boolean markRead(Long userId, Long notificationId);

    int markAllRead(Long userId);
}
