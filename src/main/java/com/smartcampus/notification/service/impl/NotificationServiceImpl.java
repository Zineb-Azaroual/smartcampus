package com.smartcampus.notification.service.impl;

import com.smartcampus.notification.domain.Notification;
import com.smartcampus.notification.domain.NotificationStatus;
import com.smartcampus.notification.domain.NotificationType;
import com.smartcampus.notification.repository.NotificationRepository;
import com.smartcampus.notification.service.NotificationService;
import com.smartcampus.notification.web.dto.NotificationDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class NotificationServiceImpl implements NotificationService {

    /** Canal privé de chaque utilisateur, côté client : /user/queue/notifications (NT-07). */
    public static final String USER_QUEUE = "/queue/notifications";

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);

    private final NotificationRepository repository;
    private final SimpMessagingTemplate messagingTemplate;

    public NotificationServiceImpl(NotificationRepository repository,
                                   SimpMessagingTemplate messagingTemplate) {
        this.repository = repository;
        this.messagingTemplate = messagingTemplate;
    }

    /**
     * Appelée après la validation de la transaction de réservation : elle a donc sa propre
     * transaction. Si elle échoue, la réservation reste enregistrée.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Notification createAndSend(Long userId, Long reservationId,
                                      NotificationType type, String message) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setReservationId(reservationId);
        n.setType(type);
        n.setMessage(message);
        n.setStatus(NotificationStatus.PENDING);
        n = repository.save(n);

        try {
            // Envoi au seul destinataire (et non plus à tous sur /topic/notifications)
            messagingTemplate.convertAndSendToUser(String.valueOf(userId), USER_QUEUE, NotificationDto.of(n));
            n.setStatus(NotificationStatus.SENT);
            n.setSentAt(LocalDateTime.now());
            log.info("Notification {} envoyée à l'utilisateur {}", type, userId);
        } catch (Exception e) {
            n.setStatus(NotificationStatus.FAILED);
            log.error("Échec envoi notification {} à l'utilisateur {}", type, userId, e);
        }
        return repository.save(n);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Notification> findForUser(Long userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Notification> latestForUser(Long userId) {
        return repository.findTop50ByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    @Override
    @Transactional
    public boolean markRead(Long userId, Long notificationId) {
        return repository.findByIdAndUserId(notificationId, userId)
                .map(n -> {
                    n.setLu(true);
                    return true;
                })
                .orElse(false);
    }

    @Override
    @Transactional
    public int markAllRead(Long userId) {
        return repository.markAllRead(userId);
    }
}
