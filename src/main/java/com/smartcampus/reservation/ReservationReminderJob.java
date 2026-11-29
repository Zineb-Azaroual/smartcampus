package com.smartcampus.reservation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * NT-02 : remplace l'ancien ReminderScheduler vide du module notification.
 * Toutes les minutes, publie un rappel pour les réservations qui commencent dans
 * smartcampus.reminder.minutes-before minutes.
 */
@Component
public class ReservationReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationReminderJob.class);

    private final ReservationService service;

    public ReservationReminderJob(ReservationService service) {
        this.service = service;
    }

    @Scheduled(cron = "${smartcampus.reminder.cron:0 * * * * *}")
    public void run() {
        try {
            int envoyes = service.envoyerRappels();
            if (envoyes > 0) {
                log.info("{} rappel(s) de réservation envoyé(s)", envoyes);
            }
        } catch (RuntimeException e) {
            log.error("Échec du passage des rappels ; nouvel essai à la prochaine minute", e);
        }
    }
}
