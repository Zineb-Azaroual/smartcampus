package com.smartcampus.reservation;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.common.ApiException;
import com.smartcampus.common.Dates;
import com.smartcampus.notification.event.ReservationCancelledEvent;
import com.smartcampus.notification.event.ReservationConfirmedEvent;
import com.smartcampus.notification.event.ReservationRefusedEvent;
import com.smartcampus.notification.event.ReservationReminderEvent;
import com.smartcampus.notification.event.ReservationRequestedEvent;
import com.smartcampus.notification.event.RoomBecameAvailableEvent;
import com.smartcampus.notification.event.RoomChangedEvent;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.reservation.ReservationDtos.AlerteDto;
import com.smartcampus.reservation.ReservationDtos.AlerteRequest;
import com.smartcampus.reservation.ReservationDtos.EmploiDuTempsDto;
import com.smartcampus.reservation.ReservationDtos.ReservationDto;
import com.smartcampus.reservation.ReservationDtos.ReservationRequest;
import com.smartcampus.room.Salle;
import com.smartcampus.room.SalleRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Règles de gestion RG2 à RG9 (conception/README.md) et publication des événements
 * que le module notification transforme en messages.
 */
@Service
public class ReservationService {

    static final Duration DUREE_MAX = Duration.ofHours(12);
    static final int ALERTES_MAX = 10;
    private static final long AUCUNE = -1L;

    private final ReservationRepository reservations;
    private final SalleRepository salles;
    private final SpringDataUserRepository users;
    private final AlerteDisponibiliteRepository alertes;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final int minutesAvantRappel;

    public ReservationService(ReservationRepository reservations, SalleRepository salles,
                              SpringDataUserRepository users, AlerteDisponibiliteRepository alertes,
                              ApplicationEventPublisher events, Clock clock,
                              @Value("${smartcampus.reminder.minutes-before:30}") int minutesAvantRappel) {
        this.reservations = reservations;
        this.salles = salles;
        this.users = users;
        this.alertes = alertes;
        this.events = events;
        this.clock = clock;
        this.minutesAvantRappel = minutesAvantRappel;
    }

    // ---------------------------------------------------------------- création

    /** UC3 / UC4 : un étudiant demande (EN_ATTENTE), un professeur réserve (CONFIRMEE). */
    @Transactional
    public ReservationDto reserver(CurrentUser user, ReservationRequest req) {
        user.require(Role.STUDENT, Role.PROFESSOR);
        verifierCreneau(req.debut(), req.fin());
        String groupe = texte(req.groupe());
        StatutReservation statut;
        if (user.is(Role.STUDENT)) {
            if (req.type() != TypeReservation.EVENEMENT) {
                throw ApiException.badRequest("Un étudiant ne peut réserver une salle que pour un événement."); // RG2
            }
            statut = StatutReservation.EN_ATTENTE; // RG5
            groupe = null;
        } else {
            statut = StatutReservation.CONFIRMEE; // RG3, RG6
            if (req.type() == TypeReservation.COURS && groupe == null) {
                throw ApiException.badRequest("Indiquez le groupe d'étudiants concerné par ce cours.");
            }
            if (req.type() == TypeReservation.EVENEMENT) {
                groupe = null;
            }
        }

        Salle salle = salleVerrouillee(req.salleId());
        verifierLibre(salle, req.debut(), req.fin(), AUCUNE); // RG7 (et séquence « demande étudiant »)
        verifierPasDejaOccupe(user, req.debut(), req.fin());
        UserEntity demandeur = utilisateur(user.id());

        Reservation r = reservations.save(new Reservation(salle, demandeur, req.debut(), req.fin(),
                req.motif().trim(), req.type(), statut, groupe, now()));

        if (statut == StatutReservation.CONFIRMEE) {
            events.publishEvent(new ReservationConfirmedEvent(r.getId(), demandeur.getId(), salle.getCode(), creneau(r)));
            refuserDemandesConcurrentes(r, null);
        } else {
            for (UserEntity admin : users.findByRoleAndActiveTrue(Role.ADMIN.name())) {
                events.publishEvent(new ReservationRequestedEvent(r.getId(), admin.getId(),
                        demandeur.nomComplet(), salle.getCode(), creneau(r)));
            }
        }
        return ReservationDto.of(r);
    }

    // ---------------------------------------------------------------- traitement administrateur

    /** RG5 + RG7 : au moment de valider, on revérifie que la salle est toujours libre. */
    @Transactional
    public ReservationDto valider(CurrentUser admin, Long id) {
        admin.require(Role.ADMIN);
        Reservation r = trouver(id);
        if (r.getStatut() == StatutReservation.EN_ATTENTE && !r.getDebut().isAfter(now())) {
            throw ApiException.conflict("Le créneau de cette demande est déjà passé : refusez-la.");
        }
        Salle salle = salleVerrouillee(r.getSalle().getId());
        if (r.getStatut() == StatutReservation.EN_ATTENTE) {
            verifierLibre(salle, r.getDebut(), r.getFin(), r.getId());
        }
        UserEntity traitePar = utilisateur(admin.id());
        r.valider(traitePar);
        events.publishEvent(new ReservationConfirmedEvent(r.getId(), r.getDemandeur().getId(),
                salle.getCode(), creneau(r)));
        refuserDemandesConcurrentes(r, traitePar);
        return ReservationDto.of(r);
    }

    @Transactional
    public ReservationDto refuser(CurrentUser admin, Long id, String raison) {
        admin.require(Role.ADMIN);
        Reservation r = trouver(id);
        r.refuser(utilisateur(admin.id()), raison.trim());
        events.publishEvent(new ReservationRefusedEvent(r.getId(), r.getDemandeur().getId(),
                r.getSalle().getCode(), creneau(r), r.getRaisonRefus()));
        return ReservationDto.of(r);
    }

    // ---------------------------------------------------------------- annulation, changement de salle

    /** RG9 : chacun annule la sienne, l'administrateur n'importe laquelle (avec une raison). */
    @Transactional
    public ReservationDto annuler(CurrentUser user, Long id, String raison) {
        Reservation r = trouverPourModification(user, id);
        boolean proprietaire = r.getDemandeur().getId().equals(user.id());
        String raisonSaisie = texte(raison);
        if (!proprietaire && raisonSaisie == null) {
            throw ApiException.badRequest("Indiquez la raison de l'annulation : elle sera envoyée au demandeur.");
        }
        boolean etaitConfirmee = r.getStatut() == StatutReservation.CONFIRMEE;
        String raisonFinale = raisonSaisie != null ? raisonSaisie : "annulée par " + r.getDemandeur().nomComplet();
        r.annuler(raisonFinale);

        for (Long destinataire : personnesConcernees(r, user, etaitConfirmee)) {
            events.publishEvent(new ReservationCancelledEvent(r.getId(), destinataire, r.getSalle().getCode(),
                    creneau(r), raisonFinale));
        }
        if (etaitConfirmee) {
            libererCreneau(r.getSalle(), r.getDebut(), r.getFin());
        }
        return ReservationDto.of(r);
    }

    /** NT-04 : déplacer une réservation dans une autre salle libre sur le même créneau. */
    @Transactional
    public ReservationDto changerSalle(CurrentUser user, Long id, Long nouvelleSalleId) {
        Reservation r = trouverPourModification(user, id);
        Salle ancienne = r.getSalle();
        if (ancienne.getId().equals(nouvelleSalleId)) {
            throw ApiException.badRequest("La réservation est déjà dans cette salle.");
        }
        Salle nouvelle = salleVerrouillee(nouvelleSalleId);
        verifierLibre(nouvelle, r.getDebut(), r.getFin(), r.getId());
        boolean etaitConfirmee = r.getStatut() == StatutReservation.CONFIRMEE;
        r.changerSalle(nouvelle);

        for (Long destinataire : personnesConcernees(r, user, etaitConfirmee)) {
            events.publishEvent(new RoomChangedEvent(r.getId(), destinataire, ancienne.getCode(),
                    nouvelle.getCode(), creneau(r)));
        }
        if (etaitConfirmee) {
            libererCreneau(ancienne, r.getDebut(), r.getFin());
            refuserDemandesConcurrentes(r, user.is(Role.ADMIN) ? utilisateur(user.id()) : null);
        }
        return ReservationDto.of(r);
    }

    // ---------------------------------------------------------------- consultation

    @Transactional(readOnly = true)
    public List<ReservationDto> mesReservations(CurrentUser user) {
        return reservations.findByDemandeurIdOrderByDebutDesc(user.id()).stream().map(ReservationDto::of).toList();
    }

    @Transactional(readOnly = true)
    public List<ReservationDto> demandesEnAttente(CurrentUser admin) {
        admin.require(Role.ADMIN);
        return reservations.findByStatutOrderByDebutAsc(StatutReservation.EN_ATTENTE).stream()
                .map(ReservationDto::of).toList();
    }

    /** UC8 : vue administrateur de toutes les réservations d'une période. */
    @Transactional(readOnly = true)
    public List<ReservationDto> toutes(CurrentUser admin, LocalDate du, LocalDate au, StatutReservation statut) {
        admin.require(Role.ADMIN);
        if (au.isBefore(du)) {
            throw ApiException.badRequest("La date de fin doit être après la date de début.");
        }
        if (du.plusDays(93).isBefore(au)) {
            throw ApiException.badRequest("Choisissez une période de 3 mois au plus.");
        }
        Set<StatutReservation> statuts = statut == null ? EnumSet.allOf(StatutReservation.class) : EnumSet.of(statut);
        return reservations.findSurPeriode(du.atStartOfDay(), au.plusDays(1).atStartOfDay(), statuts).stream()
                .map(ReservationDto::of).toList();
    }

    /**
     * Emploi du temps de la semaine contenant {@code jour} :
     * étudiant = cours de son groupe + ses demandes ; professeur = ses réservations ;
     * administrateur = toutes les réservations confirmées.
     */
    @Transactional(readOnly = true)
    public EmploiDuTempsDto emploiDuTemps(CurrentUser user, LocalDate jour) {
        LocalDate lundi = jour.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDateTime debut = lundi.atStartOfDay();
        LocalDateTime fin = debut.plusDays(7);

        Map<Long, Reservation> parId = new LinkedHashMap<>();
        if (user.is(Role.ADMIN)) {
            reservations.findSurPeriode(debut, fin, EnumSet.of(StatutReservation.CONFIRMEE))
                    .forEach(r -> parId.put(r.getId(), r));
        } else {
            if (user.is(Role.STUDENT) && user.groupe() != null) {
                reservations.findCoursDuGroupe(user.groupe(), debut, fin, TypeReservation.COURS,
                        StatutReservation.CONFIRMEE).forEach(r -> parId.put(r.getId(), r));
            }
            reservations.findByDemandeurIdOrderByDebutDesc(user.id()).stream()
                    .filter(Reservation::estActive)
                    .filter(r -> r.getDebut().isBefore(fin) && r.getFin().isAfter(debut))
                    .forEach(r -> parId.put(r.getId(), r));
        }
        List<ReservationDto> creneaux = parId.values().stream()
                .sorted(Comparator.comparing(Reservation::getDebut))
                .map(ReservationDto::of).toList();
        return new EmploiDuTempsDto(lundi, creneaux);
    }

    /** CB-01 (chatbot) : le cours en cours ou le prochain cours de l'utilisateur. */
    @Transactional(readOnly = true)
    public Optional<ReservationDto> prochainCours(CurrentUser user) {
        LocalDateTime now = now();
        Optional<Reservation> cours = Optional.empty();
        if (user.is(Role.STUDENT) && user.groupe() != null) {
            cours = reservations.findCoursDuGroupe(user.groupe(), now, now.plusDays(60), TypeReservation.COURS,
                    StatutReservation.CONFIRMEE).stream().findFirst();
        } else if (user.is(Role.PROFESSOR)) {
            cours = reservations.findByDemandeurIdOrderByDebutDesc(user.id()).stream()
                    .filter(r -> r.getType() == TypeReservation.COURS && r.getStatut() == StatutReservation.CONFIRMEE)
                    .filter(r -> r.getFin().isAfter(now))
                    .min(Comparator.comparing(Reservation::getDebut));
        }
        return cours.map(ReservationDto::of);
    }

    // ---------------------------------------------------------------- alertes de disponibilité (NT-05)

    @Transactional
    public AlerteDto creerAlerte(CurrentUser user, Long salleId, AlerteRequest req) {
        user.require(Role.STUDENT, Role.PROFESSOR);
        verifierCreneau(req.debut(), req.fin());
        Salle salle = salles.findById(salleId).orElseThrow(() -> ApiException.notFound("Salle introuvable."));
        if (reservations.findChevauchements(salle.getId(), req.debut(), req.fin(), StatutReservation.CONFIRMEE,
                AUCUNE).isEmpty()) {
            throw ApiException.conflict("La salle " + salle.getCode() + " est libre sur ce créneau : vous pouvez la réserver.");
        }
        if (alertes.countByUtilisateurIdAndFinGreaterThan(user.id(), now()) >= ALERTES_MAX) {
            throw ApiException.conflict("Vous avez déjà " + ALERTES_MAX + " alertes actives. Supprimez-en une d'abord.");
        }
        AlerteDisponibilite a = alertes.save(new AlerteDisponibilite(utilisateur(user.id()), salle,
                req.debut(), req.fin(), now()));
        return AlerteDto.of(a);
    }

    @Transactional(readOnly = true)
    public List<AlerteDto> mesAlertes(CurrentUser user) {
        return alertes.findByUtilisateurIdAndFinGreaterThanOrderByDebutAsc(user.id(), now()).stream()
                .map(AlerteDto::of).toList();
    }

    @Transactional
    public void supprimerAlerte(CurrentUser user, Long id) {
        AlerteDisponibilite a = alertes.findByIdAndUtilisateurId(id, user.id())
                .orElseThrow(() -> ApiException.notFound("Alerte introuvable."));
        alertes.delete(a);
    }

    // ---------------------------------------------------------------- rappels (NT-02)

    /** Publie un rappel, une seule fois, pour chaque réservation confirmée qui commence bientôt. */
    @Transactional
    public int envoyerRappels() {
        LocalDateTime now = now();
        int envoyes = 0;
        for (Reservation r : reservations.findByStatutAndRappelEnvoyeFalseAndDebutGreaterThanAndDebutLessThanEqual(
                StatutReservation.CONFIRMEE, now, now.plusMinutes(minutesAvantRappel))) {
            if (reservations.marquerRappelEnvoye(r.getId()) == 1) {
                events.publishEvent(new ReservationReminderEvent(r.getId(), r.getDemandeur().getId(),
                        r.getSalle().getCode(), creneau(r)));
                envoyes++;
            }
        }
        return envoyes;
    }

    // ---------------------------------------------------------------- outils

    /**
     * Personnes à prévenir d'une annulation ou d'un changement de salle : le demandeur s'il n'est
     * pas l'auteur de l'action, et les étudiants du groupe si c'était un cours confirmé.
     */
    private Set<Long> personnesConcernees(Reservation r, CurrentUser auteur, boolean etaitConfirmee) {
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(r.getDemandeur().getId());
        if (etaitConfirmee && r.getType() == TypeReservation.COURS && r.getGroupe() != null) {
            users.findByRoleAndGroupeAndActiveTrue(Role.STUDENT.name(), r.getGroupe())
                    .forEach(u -> ids.add(u.getId()));
        }
        ids.remove(auteur.id());
        return ids;
    }

    /** Prévient les abonnés dont le créneau est maintenant entièrement libre, puis supprime leur alerte. */
    private void libererCreneau(Salle salle, LocalDateTime debut, LocalDateTime fin) {
        LocalDateTime now = now();
        List<AlerteDisponibilite> aTraiter = new ArrayList<>(
                alertes.findBySalleIdAndDebutLessThanAndFinGreaterThan(salle.getId(), fin, debut));
        for (AlerteDisponibilite a : aTraiter) {
            if (!a.getFin().isAfter(now)) {
                alertes.delete(a);
                continue;
            }
            boolean libre = reservations.findChevauchements(salle.getId(), a.getDebut(), a.getFin(),
                    StatutReservation.CONFIRMEE, AUCUNE).isEmpty();
            if (libre) {
                events.publishEvent(new RoomBecameAvailableEvent(salle.getId(), salle.getCode(),
                        Dates.creneau(a.getDebut(), a.getFin()), a.getUtilisateur().getId()));
                alertes.delete(a);
            }
        }
    }

    private void refuserDemandesConcurrentes(Reservation confirmee, UserEntity traitePar) {
        String raison = "la salle " + confirmee.getSalle().getCode()
                + " a été attribuée à une autre réservation sur ce créneau.";
        for (Reservation autre : reservations.findChevauchements(confirmee.getSalle().getId(), confirmee.getDebut(),
                confirmee.getFin(), StatutReservation.EN_ATTENTE, confirmee.getId())) {
            autre.refuser(traitePar, raison);
            events.publishEvent(new ReservationRefusedEvent(autre.getId(), autre.getDemandeur().getId(),
                    autre.getSalle().getCode(), creneau(autre), raison));
        }
    }

    private void verifierPasDejaOccupe(CurrentUser user, LocalDateTime debut, LocalDateTime fin) {
        reservations.findDuDemandeurSurPeriode(user.id(), debut, fin,
                        EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.EN_ATTENTE)).stream()
                .findFirst()
                .ifPresent(existante -> {
                    String quoi = existante.getStatut() == StatutReservation.EN_ATTENTE
                            ? "une demande en attente" : "une réservation";
                    throw ApiException.conflict("Vous avez déjà " + quoi + " sur ce créneau : "
                            + existante.getSalle().getCode() + ", " + creneau(existante) + ".");
                });
    }

    private void verifierCreneau(LocalDateTime debut, LocalDateTime fin) {
        if (!fin.isAfter(debut)) {
            throw ApiException.badRequest("La fin doit être après le début."); // RG8
        }
        if (!debut.isAfter(now())) {
            throw ApiException.badRequest("Le créneau doit commencer dans le futur.");
        }
        if (Duration.between(debut, fin).compareTo(DUREE_MAX) > 0) {
            throw ApiException.badRequest("Une réservation ne peut pas dépasser 12 heures.");
        }
    }

    private void verifierLibre(Salle salle, LocalDateTime debut, LocalDateTime fin, Long excludeId) {
        if (!reservations.findChevauchements(salle.getId(), debut, fin, StatutReservation.CONFIRMEE, excludeId)
                .isEmpty()) {
            throw ApiException.conflict("La salle " + salle.getCode() + " est déjà réservée sur ce créneau.");
        }
    }

    /** Existence n'est pas autorisation : un tiers reçoit 404, comme si la réservation n'existait pas. */
    private Reservation trouverPourModification(CurrentUser user, Long id) {
        Reservation r = trouver(id);
        if (!user.is(Role.ADMIN) && !r.getDemandeur().getId().equals(user.id())) {
            throw ApiException.notFound("Réservation introuvable.");
        }
        if (!r.getFin().isAfter(now())) {
            throw ApiException.conflict("Cette réservation est terminée.");
        }
        return r;
    }

    private Reservation trouver(Long id) {
        return reservations.findById(id).orElseThrow(() -> ApiException.notFound("Réservation introuvable."));
    }

    private Salle salleVerrouillee(Long salleId) {
        return salles.findByIdForUpdate(salleId).orElseThrow(() -> ApiException.notFound("Salle introuvable."));
    }

    private UserEntity utilisateur(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private static String creneau(Reservation r) {
        return Dates.creneau(r.getDebut(), r.getFin());
    }

    private static String texte(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
