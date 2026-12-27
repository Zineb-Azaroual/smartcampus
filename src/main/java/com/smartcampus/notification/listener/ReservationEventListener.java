package com.smartcampus.notification.listener;

import com.smartcampus.notification.domain.NotificationType;
import com.smartcampus.notification.event.EquipmentReservationCancelledEvent;
import com.smartcampus.notification.event.EquipmentReservationConfirmedEvent;
import com.smartcampus.notification.event.EquipmentReservationRefusedEvent;
import com.smartcampus.notification.event.EquipmentReservationRequestedEvent;
import com.smartcampus.notification.event.ReservationCancelledEvent;
import com.smartcampus.notification.event.ReservationConfirmedEvent;
import com.smartcampus.notification.event.ReservationRefusedEvent;
import com.smartcampus.notification.event.ReservationReminderEvent;
import com.smartcampus.notification.event.ReservationRequestedEvent;
import com.smartcampus.notification.event.RoomBecameAvailableEvent;
import com.smartcampus.notification.event.RoomChangedEvent;
import com.smartcampus.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Transforme les événements du module Réservation en notifications.
 * Les événements sont traités APRÈS la validation de la transaction : on ne prévient jamais
 * d'une réservation qui a finalement échoué, et un échec d'envoi n'annule pas la réservation.
 */
@Component
public class ReservationEventListener {

    private static final Logger log = LoggerFactory.getLogger(ReservationEventListener.class);

    private final NotificationService notificationService;

    public ReservationEventListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReservationConfirmed(ReservationConfirmedEvent event) {
        String msg = String.format("Votre réservation de la salle %s (%s) est confirmée.",
                event.roomName(), event.startTime());
        send(event.userId(), event.reservationId(), NotificationType.CONFIRMATION_RESERVATION, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReservationCancelled(ReservationCancelledEvent event) {
        String msg = String.format("La réservation de la salle %s (%s) a été annulée. Raison : %s",
                event.roomName(), event.slot(), event.reason());
        send(event.userId(), event.reservationId(), NotificationType.ANNULATION_RESERVATION, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onRoomBecameAvailable(RoomBecameAvailableEvent event) {
        String msg = String.format("La salle %s est maintenant libre (%s). Vous pouvez la réserver.",
                event.roomName(), event.availableFrom());
        send(event.userId(), null, NotificationType.SALLE_DISPONIBLE, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReservationRequested(ReservationRequestedEvent event) {
        String msg = String.format("Nouvelle demande de %s : salle %s (%s). À valider ou refuser.",
                event.requesterName(), event.roomName(), event.slot());
        send(event.userId(), event.reservationId(), NotificationType.NOUVELLE_DEMANDE, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReservationRefused(ReservationRefusedEvent event) {
        String msg = String.format("Votre demande pour la salle %s (%s) a été refusée. Raison : %s",
                event.roomName(), event.slot(), event.reason());
        send(event.userId(), event.reservationId(), NotificationType.REFUS_DEMANDE, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onRoomChanged(RoomChangedEvent event) {
        String msg = String.format("Changement de salle (%s) : la salle %s est remplacée par la salle %s.",
                event.slot(), event.oldRoomName(), event.newRoomName());
        send(event.userId(), event.reservationId(), NotificationType.CHANGEMENT_SALLE, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReminder(ReservationReminderEvent event) {
        String msg = String.format("Rappel : votre réservation en salle %s commence bientôt (%s).",
                event.roomName(), event.slot());
        send(event.userId(), event.reservationId(), NotificationType.RAPPEL_RESERVATION, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onEquipmentRequested(EquipmentReservationRequestedEvent event) {
        String msg = String.format("Nouvelle demande d'équipement de %s : %d × %s (%s). À valider ou refuser.",
                event.requesterName(), event.quantity(), event.equipmentName(), event.slot());
        send(event.adminUserId(), event.reservationId(), NotificationType.NOUVELLE_DEMANDE_EQUIPEMENT, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onEquipmentConfirmed(EquipmentReservationConfirmedEvent event) {
        String msg = String.format("Votre réservation de %d × %s (%s) est confirmée.",
                event.quantity(), event.equipmentName(), event.slot());
        send(event.userId(), event.reservationId(), NotificationType.CONFIRMATION_EQUIPEMENT, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onEquipmentRefused(EquipmentReservationRefusedEvent event) {
        String msg = String.format("Votre demande de %d × %s (%s) a été refusée. Raison : %s",
                event.quantity(), event.equipmentName(), event.slot(), event.reason());
        send(event.userId(), event.reservationId(), NotificationType.REFUS_EQUIPEMENT, msg);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onEquipmentCancelled(EquipmentReservationCancelledEvent event) {
        String msg = String.format("Votre réservation de %d × %s (%s) a été annulée. Raison : %s",
                event.quantity(), event.equipmentName(), event.slot(), event.reason());
        send(event.userId(), event.reservationId(), NotificationType.ANNULATION_EQUIPEMENT, msg);
    }

    private void send(Long userId, Long reservationId, NotificationType type, String message) {
        try {
            notificationService.createAndSend(userId, reservationId, type, message);
        } catch (RuntimeException e) {
            // La réservation est déjà enregistrée : on journalise sans faire échouer la requête.
            log.error("Notification {} non enregistrée pour l'utilisateur {}", type, userId, e);
        }
    }
}
