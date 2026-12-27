package com.smartcampus.equipement;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.common.ApiException;
import com.smartcampus.common.Dates;
import com.smartcampus.equipement.EquipementDtos.EquipementDto;
import com.smartcampus.equipement.EquipementDtos.EquipementRequest;
import com.smartcampus.equipement.EquipementDtos.OccupationEquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementRequest;
import com.smartcampus.notification.event.EquipmentReservationCancelledEvent;
import com.smartcampus.notification.event.EquipmentReservationConfirmedEvent;
import com.smartcampus.notification.event.EquipmentReservationRefusedEvent;
import com.smartcampus.notification.event.EquipmentReservationRequestedEvent;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.reservation.StatutReservation;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Gestion du catalogue d'équipements scolaires (stock par quantité) et des réservations autonomes.
 * Aligne les règles sur celles des salles :
 *  - Étudiant : demande créée EN_ATTENTE, validée ou refusée par l'administrateur ;
 *  - Professeur : réservation CONFIRMEE immédiatement si le stock est disponible ;
 *  - Administrateur : gère le catalogue, valide/refuse les demandes, annule avec raison ;
 *  - Zéro sur-réservation : ligne d'équipement verrouillée (PESSIMISTIC_WRITE) + pic simultané exact.
 */
@Service
public class EquipementService {

    static final Duration DUREE_MAX = Duration.ofHours(12);
    private static final long AUCUNE = -1L;

    private final EquipementRepository equipements;
    private final ReservationEquipementRepository reservations;
    private final SpringDataUserRepository users;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public EquipementService(EquipementRepository equipements,
                             ReservationEquipementRepository reservations,
                             SpringDataUserRepository users,
                             ApplicationEventPublisher events,
                             Clock clock) {
        this.equipements = equipements;
        this.reservations = reservations;
        this.users = users;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- catalogue (consultation & admin)

    /**
     * Liste filtrée du catalogue. Si debut et fin sont fournis, calcule la quantité réellement
     * disponible sur l'ensemble du créneau [debut, fin[ (en ne comptant que les CONFIRMEE).
     */
    @Transactional(readOnly = true)
    public List<EquipementDto> lister(CategorieEquipement categorie, LocalDateTime debut, LocalDateTime fin,
                                      boolean inclureInactifs) {
        if ((debut == null) != (fin == null)) {
            throw ApiException.badRequest("Indiquez à la fois le début et la fin du créneau.");
        }
        Map<Long, List<ReservationEquipement>> confirmeesParEquip = Map.of();
        Map<Long, Long> enAttenteParEquip = Map.of();
        boolean avecCreneau = debut != null;
        if (avecCreneau) {
            if (!fin.isAfter(debut)) {
                throw ApiException.badRequest("La fin doit être après le début.");
            }
            List<ReservationEquipement> surCreneau = reservations.findSurPeriode(debut, fin,
                    EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.EN_ATTENTE));
            confirmeesParEquip = surCreneau.stream()
                    .filter(r -> r.getStatut() == StatutReservation.CONFIRMEE)
                    .collect(Collectors.groupingBy(r -> r.getEquipement().getId()));
            enAttenteParEquip = surCreneau.stream()
                    .filter(r -> r.getStatut() == StatutReservation.EN_ATTENTE)
                    .collect(Collectors.groupingBy(r -> r.getEquipement().getId(), Collectors.counting()));
        }
        Map<Long, List<ReservationEquipement>> confirmees = confirmeesParEquip;
        Map<Long, Long> demandes = enAttenteParEquip;

        List<Equipement> source = inclureInactifs
                ? equipements.findAllByOrderByCategorieAscNomAsc()
                : equipements.findByActifTrueOrderByCategorieAscNomAsc();

        return source.stream()
                .filter(e -> categorie == null || e.getCategorie() == categorie)
                .map(e -> {
                    if (!avecCreneau) {
                        return EquipementDto.of(e);
                    }
                    int occupe = picSimultane(confirmees.getOrDefault(e.getId(), List.of()), debut, fin);
                    int dispo = Math.max(0, e.getQuantiteTotale() - occupe);
                    int nbDemandes = demandes.getOrDefault(e.getId(), 0L).intValue();
                    return EquipementDto.of(e, dispo, nbDemandes);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public EquipementDto consulter(Long id) {
        return EquipementDto.of(trouverEquipement(id));
    }

    @Transactional(readOnly = true)
    public List<OccupationEquipementDto> occupation(Long equipementId, LocalDate jour) {
        Equipement e = trouverEquipement(equipementId);
        LocalDateTime debut = jour.atStartOfDay();
        return reservations.findSurPeriode(debut, debut.plusDays(1),
                        EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.EN_ATTENTE)).stream()
                .filter(r -> r.getEquipement().getId().equals(e.getId()))
                .map(r -> new OccupationEquipementDto(r.getDebut(), r.getFin(), r.getQuantite(), r.getStatut()))
                .toList();
    }

    @Transactional
    public EquipementDto creer(CurrentUser admin, EquipementRequest req) {
        admin.require(Role.ADMIN);
        String code = req.code().trim();
        verifierCodeLibre(code, null);
        Equipement e = equipements.save(new Equipement(code, req.nom().trim(), req.categorie(),
                req.quantiteTotale(), texte(req.description())));
        return EquipementDto.of(e);
    }

    @Transactional
    public EquipementDto modifier(CurrentUser admin, Long id, EquipementRequest req) {
        admin.require(Role.ADMIN);
        Equipement e = equipementVerrouille(id);
        String code = req.code().trim();
        verifierCodeLibre(code, id);
        if (req.quantiteTotale() < e.getQuantiteTotale()) {
            List<ReservationEquipement> futures = reservations.findActivesFutures(
                    e.getId(), StatutReservation.CONFIRMEE, now());
            int pic = picSimultaneGlobal(futures);
            if (req.quantiteTotale() < pic) {
                throw ApiException.conflict("Impossible de réduire le stock à " + req.quantiteTotale()
                        + " : " + pic + " exemplaire(s) sont déjà confirmés sur un créneau à venir.");
            }
        }
        e.modifier(code, req.nom().trim(), req.categorie(), req.quantiteTotale(), texte(req.description()));
        return EquipementDto.of(e);
    }

    @Transactional
    public EquipementDto changerActif(CurrentUser admin, Long id, boolean actif) {
        admin.require(Role.ADMIN);
        Equipement e = equipementVerrouille(id);
        e.setActif(actif);
        return EquipementDto.of(e);
    }

    // ---------------------------------------------------------------- réservations d'équipements

    @Transactional
    public ReservationEquipementDto reserver(CurrentUser user, ReservationEquipementRequest req) {
        user.require(Role.STUDENT, Role.PROFESSOR);
        verifierCreneau(req.debut(), req.fin());
        StatutReservation statut = user.is(Role.STUDENT) ? StatutReservation.EN_ATTENTE : StatutReservation.CONFIRMEE;

        Equipement equipement = equipementVerrouille(req.equipementId());
        if (!equipement.isActif()) {
            throw ApiException.conflict("Cet équipement est temporairement indisponible.");
        }
        if (req.quantite() > equipement.getQuantiteTotale()) {
            throw ApiException.badRequest("Quantité demandée (" + req.quantite()
                    + ") supérieure au stock total (" + equipement.getQuantiteTotale() + ").");
        }
        verifierStockDisponible(equipement, req.quantite(), req.debut(), req.fin(), AUCUNE);

        UserEntity demandeur = utilisateur(user.id());
        ReservationEquipement r = reservations.save(new ReservationEquipement(
                equipement, demandeur, req.quantite(), req.debut(), req.fin(),
                req.motif().trim(), statut, now()));

        if (statut == StatutReservation.CONFIRMEE) {
            events.publishEvent(new EquipmentReservationConfirmedEvent(
                    r.getId(), demandeur.getId(), equipement.getNom(), r.getQuantite(), creneau(r)));
            refuserDemandesInsuffisantes(equipement, r, null);
        } else {
            for (UserEntity admin : users.findByRoleAndActiveTrue(Role.ADMIN.name())) {
                events.publishEvent(new EquipmentReservationRequestedEvent(
                        r.getId(), admin.getId(), demandeur.nomComplet(),
                        equipement.getNom(), r.getQuantite(), creneau(r)));
            }
        }
        return ReservationEquipementDto.of(r);
    }

    @Transactional
    public ReservationEquipementDto valider(CurrentUser admin, Long id) {
        admin.require(Role.ADMIN);
        ReservationEquipement r = trouverReservation(id);
        if (r.getStatut() == StatutReservation.EN_ATTENTE && !r.getDebut().isAfter(now())) {
            throw ApiException.conflict("Le créneau de cette demande est déjà passé : refusez-la.");
        }
        Equipement equipement = equipementVerrouille(r.getEquipement().getId());
        if (r.getStatut() == StatutReservation.EN_ATTENTE) {
            verifierStockDisponible(equipement, r.getQuantite(), r.getDebut(), r.getFin(), r.getId());
        }
        UserEntity traitePar = utilisateur(admin.id());
        r.valider(traitePar);
        events.publishEvent(new EquipmentReservationConfirmedEvent(
                r.getId(), r.getDemandeur().getId(), equipement.getNom(), r.getQuantite(), creneau(r)));
        refuserDemandesInsuffisantes(equipement, r, traitePar);
        return ReservationEquipementDto.of(r);
    }

    @Transactional
    public ReservationEquipementDto refuser(CurrentUser admin, Long id, String raison) {
        admin.require(Role.ADMIN);
        ReservationEquipement r = trouverReservation(id);
        r.refuser(utilisateur(admin.id()), raison.trim());
        events.publishEvent(new EquipmentReservationRefusedEvent(
                r.getId(), r.getDemandeur().getId(), r.getEquipement().getNom(),
                r.getQuantite(), creneau(r), r.getRaisonRefus()));
        return ReservationEquipementDto.of(r);
    }

    @Transactional
    public ReservationEquipementDto annuler(CurrentUser user, Long id, String raison) {
        ReservationEquipement r = trouverPourModification(user, id);
        boolean proprietaire = r.getDemandeur().getId().equals(user.id());
        String raisonSaisie = texte(raison);
        if (!proprietaire && raisonSaisie == null) {
            throw ApiException.badRequest("Indiquez la raison de l'annulation : elle sera envoyée au demandeur.");
        }
        String raisonFinale = raisonSaisie != null ? raisonSaisie : "annulée par " + r.getDemandeur().nomComplet();
        r.annuler(raisonFinale);
        if (!proprietaire) {
            events.publishEvent(new EquipmentReservationCancelledEvent(
                    r.getId(), r.getDemandeur().getId(), r.getEquipement().getNom(),
                    r.getQuantite(), creneau(r), raisonFinale));
        }
        return ReservationEquipementDto.of(r);
    }

    // ---------------------------------------------------------------- consultation réservations

    @Transactional(readOnly = true)
    public List<ReservationEquipementDto> mesReservations(CurrentUser user) {
        return reservations.findByDemandeurIdOrderByDebutDesc(user.id()).stream()
                .map(ReservationEquipementDto::of).toList();
    }

    @Transactional(readOnly = true)
    public List<ReservationEquipementDto> demandesEnAttente(CurrentUser admin) {
        admin.require(Role.ADMIN);
        return reservations.findByStatutOrderByDebutAsc(StatutReservation.EN_ATTENTE).stream()
                .map(ReservationEquipementDto::of).toList();
    }

    @Transactional(readOnly = true)
    public List<ReservationEquipementDto> toutes(CurrentUser admin, LocalDate du, LocalDate au,
                                                 StatutReservation statut) {
        admin.require(Role.ADMIN);
        if (au.isBefore(du)) {
            throw ApiException.badRequest("La date de fin doit être après la date de début.");
        }
        if (du.plusDays(93).isBefore(au)) {
            throw ApiException.badRequest("Choisissez une période de 3 mois au plus.");
        }
        Set<StatutReservation> statuts = statut == null ? EnumSet.allOf(StatutReservation.class) : EnumSet.of(statut);
        return reservations.findSurPeriode(du.atStartOfDay(), au.plusDays(1).atStartOfDay(), statuts).stream()
                .map(ReservationEquipementDto::of).toList();
    }

    // ---------------------------------------------------------------- outils

    /**
     * Refuse automatiquement les demandes EN_ATTENTE qui ne peuvent plus être satisfaites
     * après la confirmation de {@code confirmee} sur cet équipement.
     */
    private void refuserDemandesInsuffisantes(Equipement equipement, ReservationEquipement confirmee,
                                              UserEntity traitePar) {
        List<ReservationEquipement> candidates = reservations.findChevauchements(
                equipement.getId(), confirmee.getDebut(), confirmee.getFin(),
                StatutReservation.EN_ATTENTE, confirmee.getId());
        for (ReservationEquipement autre : candidates) {
            List<ReservationEquipement> confirmeesSurAutre = reservations.findChevauchements(
                    equipement.getId(), autre.getDebut(), autre.getFin(),
                    StatutReservation.CONFIRMEE, autre.getId());
            int occupe = picSimultane(confirmeesSurAutre, autre.getDebut(), autre.getFin());
            int restant = equipement.getQuantiteTotale() - occupe;
            if (autre.getQuantite() > restant) {
                String raison = "stock insuffisant pour « " + equipement.getNom()
                        + " » sur ce créneau (" + Math.max(0, restant) + " disponible(s)).";
                autre.refuser(traitePar, raison);
                events.publishEvent(new EquipmentReservationRefusedEvent(
                        autre.getId(), autre.getDemandeur().getId(), equipement.getNom(),
                        autre.getQuantite(), creneau(autre), raison));
            }
        }
    }

    private void verifierStockDisponible(Equipement equipement, int quantite,
                                         LocalDateTime debut, LocalDateTime fin, Long excludeId) {
        List<ReservationEquipement> chevauchements = reservations.findChevauchements(
                equipement.getId(), debut, fin, StatutReservation.CONFIRMEE, excludeId);
        int occupe = picSimultane(chevauchements, debut, fin);
        int dispo = Math.max(0, equipement.getQuantiteTotale() - occupe);
        if (quantite > dispo) {
            throw ApiException.conflict("Stock insuffisant pour « " + equipement.getNom()
                    + " » sur ce créneau : " + dispo + " disponible(s) sur "
                    + equipement.getQuantiteTotale() + ".");
        }
    }

    /**
     * Calcule la quantité maximale simultanément réservée à l'intérieur de [debut, fin[.
     * Les fins sont traitées avant les débuts à instant égal : deux créneaux collés ne se cumulent pas.
     */
    static int picSimultane(List<ReservationEquipement> chevauchements, LocalDateTime debut, LocalDateTime fin) {
        if (chevauchements.isEmpty()) {
            return 0;
        }
        record Point(LocalDateTime t, int delta) {
        }
        List<Point> points = new ArrayList<>(chevauchements.size() * 2);
        for (ReservationEquipement r : chevauchements) {
            LocalDateTime d = r.getDebut().isBefore(debut) ? debut : r.getDebut();
            LocalDateTime f = r.getFin().isAfter(fin) ? fin : r.getFin();
            if (f.isAfter(d)) {
                points.add(new Point(d, r.getQuantite()));
                points.add(new Point(f, -r.getQuantite()));
            }
        }
        points.sort(Comparator.comparing(Point::t).thenComparingInt(Point::delta));
        int courant = 0;
        int max = 0;
        for (Point p : points) {
            courant += p.delta();
            if (courant > max) {
                max = courant;
            }
        }
        return max;
    }

    private static int picSimultaneGlobal(List<ReservationEquipement> liste) {
        if (liste.isEmpty()) {
            return 0;
        }
        LocalDateTime min = liste.stream().map(ReservationEquipement::getDebut).min(LocalDateTime::compareTo).orElseThrow();
        LocalDateTime max = liste.stream().map(ReservationEquipement::getFin).max(LocalDateTime::compareTo).orElseThrow();
        return picSimultane(liste, min, max);
    }

    private void verifierCreneau(LocalDateTime debut, LocalDateTime fin) {
        if (!fin.isAfter(debut)) {
            throw ApiException.badRequest("La fin doit être après le début.");
        }
        if (!debut.isAfter(now())) {
            throw ApiException.badRequest("Le créneau doit commencer dans le futur.");
        }
        if (Duration.between(debut, fin).compareTo(DUREE_MAX) > 0) {
            throw ApiException.badRequest("Une réservation ne peut pas dépasser 12 heures.");
        }
    }

    private void verifierCodeLibre(String code, Long idActuel) {
        equipements.findByCodeIgnoreCase(code)
                .filter(autre -> !autre.getId().equals(idActuel))
                .ifPresent(autre -> {
                    throw ApiException.conflict("Un équipement porte déjà le code « " + code + " ».");
                });
    }

    private ReservationEquipement trouverPourModification(CurrentUser user, Long id) {
        ReservationEquipement r = trouverReservation(id);
        if (!user.is(Role.ADMIN) && !r.getDemandeur().getId().equals(user.id())) {
            throw ApiException.notFound("Réservation d'équipement introuvable.");
        }
        if (!r.getFin().isAfter(now())) {
            throw ApiException.conflict("Cette réservation d'équipement est terminée.");
        }
        return r;
    }

    private Equipement trouverEquipement(Long id) {
        return equipements.findById(id)
                .orElseThrow(() -> ApiException.notFound("Équipement introuvable."));
    }

    private Equipement equipementVerrouille(Long id) {
        return equipements.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Équipement introuvable."));
    }

    private ReservationEquipement trouverReservation(Long id) {
        return reservations.findById(id)
                .orElseThrow(() -> ApiException.notFound("Réservation d'équipement introuvable."));
    }

    private UserEntity utilisateur(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable."));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private static String creneau(ReservationEquipement r) {
        return Dates.creneau(r.getDebut(), r.getFin());
    }

    private static String texte(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
