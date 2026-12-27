package com.smartcampus.room;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.common.ApiException;
import com.smartcampus.reservation.Reservation;
import com.smartcampus.reservation.ReservationRepository;
import com.smartcampus.reservation.StatutReservation;
import com.smartcampus.room.RoomDtos.DepartementDto;
import com.smartcampus.room.RoomDtos.OccupationDto;
import com.smartcampus.room.RoomDtos.SalleDto;
import com.smartcampus.room.RoomDtos.SalleRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** UC2 (consulter les salles et leur disponibilité) et UC9 (gérer les salles et les départements). */
@Service
public class RoomService {

    private final SalleRepository salles;
    private final DepartementRepository departements;
    private final ReservationRepository reservations;

    public RoomService(SalleRepository salles, DepartementRepository departements,
                       ReservationRepository reservations) {
        this.salles = salles;
        this.departements = departements;
        this.reservations = reservations;
    }

    // ---------------------------------------------------------------- départements

    @Transactional(readOnly = true)
    public List<DepartementDto> departements() {
        return departements.findAllByOrderByNomAsc().stream().map(DepartementDto::of).toList();
    }

    @Transactional
    public DepartementDto creerDepartement(CurrentUser admin, String nom) {
        admin.require(Role.ADMIN);
        String propre = nom.trim();
        if (departements.findByNomIgnoreCase(propre).isPresent()) {
            throw ApiException.conflict("Le département « " + propre + " » existe déjà.");
        }
        return DepartementDto.of(departements.save(new Departement(propre)));
    }

    @Transactional
    public DepartementDto renommerDepartement(CurrentUser admin, Long id, String nom) {
        admin.require(Role.ADMIN);
        Departement d = departements.findById(id).orElseThrow(() -> ApiException.notFound("Département introuvable."));
        String propre = nom.trim();
        departements.findByNomIgnoreCase(propre)
                .filter(autre -> !autre.getId().equals(id))
                .ifPresent(autre -> {
                    throw ApiException.conflict("Le département « " + propre + " » existe déjà.");
                });
        d.renommer(propre);
        return DepartementDto.of(d);
    }

    // ---------------------------------------------------------------- salles

    /**
     * Liste filtrée. Si debut et fin sont donnés, chaque salle porte « disponible » :
     * vrai si aucune réservation CONFIRMEE ne chevauche le créneau (RG7).
     */
    @Transactional(readOnly = true)
    public List<SalleDto> salles(TypeSalle type, Long departementId, Integer capaciteMin,
                                 LocalDateTime debut, LocalDateTime fin) {
        if ((debut == null) != (fin == null)) {
            throw ApiException.badRequest("Indiquez à la fois le début et la fin du créneau.");
        }
        Set<Long> occupees = Set.of();
        Map<Long, Long> enAttente = Map.of();
        if (debut != null) {
            if (!fin.isAfter(debut)) {
                throw ApiException.badRequest("La fin doit être après le début.");
            }
            List<Reservation> surCreneau = reservations.findSurPeriode(debut, fin,
                    EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.EN_ATTENTE));
            occupees = surCreneau.stream()
                    .filter(r -> r.getStatut() == StatutReservation.CONFIRMEE)
                    .map(r -> r.getSalle().getId())
                    .collect(Collectors.toSet());
            enAttente = surCreneau.stream()
                    .filter(r -> r.getStatut() == StatutReservation.EN_ATTENTE)
                    .collect(Collectors.groupingBy(r -> r.getSalle().getId(), Collectors.counting()));
        }
        Set<Long> busy = occupees;
        Map<Long, Long> demandes = enAttente;
        boolean avecCreneau = debut != null;
        return salles.findAllByOrderByCodeAsc().stream()
                .filter(s -> type == null || s.getType() == type)
                .filter(s -> departementId == null
                        || (s.getDepartement() != null && s.getDepartement().getId().equals(departementId)))
                .filter(s -> capaciteMin == null || s.getCapacite() >= capaciteMin)
                .map(s -> avecCreneau
                        ? SalleDto.of(s, !busy.contains(s.getId()), demandes.getOrDefault(s.getId(), 0L).intValue())
                        : SalleDto.of(s))
                .toList();
    }

    @Transactional(readOnly = true)
    public SalleDto salle(Long id) {
        return SalleDto.of(trouver(id));
    }

    @Transactional
    public SalleDto creerSalle(CurrentUser admin, SalleRequest req) {
        admin.require(Role.ADMIN);
        String code = req.code().trim();
        verifierCodeLibre(code, null);
        Salle s = new Salle(code, req.type(), req.capacite(), departementPour(req));
        return SalleDto.of(salles.save(s));
    }

    @Transactional
    public SalleDto modifierSalle(CurrentUser admin, Long id, SalleRequest req) {
        admin.require(Role.ADMIN);
        Salle s = trouver(id);
        String code = req.code().trim();
        verifierCodeLibre(code, id);
        s.modifier(code, req.type(), req.capacite(), departementPour(req));
        return SalleDto.of(s);
    }

    /** Créneaux confirmés et demandes en attente d'une salle pour un jour donné. */
    @Transactional(readOnly = true)
    public List<OccupationDto> occupation(Long salleId, LocalDate jour) {
        Salle s = trouver(salleId);
        return occupations(jour).getOrDefault(s.getId(), List.of());
    }

    /** Même chose pour toutes les salles, en une seule requête : clé = identifiant de la salle. */
    @Transactional(readOnly = true)
    public Map<Long, List<OccupationDto>> occupations(LocalDate jour) {
        LocalDateTime debut = jour.atStartOfDay();
        return reservations.findSurPeriode(debut, debut.plusDays(1),
                        EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.EN_ATTENTE)).stream()
                .collect(Collectors.groupingBy(r -> r.getSalle().getId(),
                        Collectors.mapping(RoomService::occupation, Collectors.toList())));
    }

    private static OccupationDto occupation(Reservation r) {
        return new OccupationDto(r.getDebut(), r.getFin(), r.getType(), r.getStatut());
    }

    /** RG10 : un amphi n'a pas de département ; les autres salles en ont un. */
    private Departement departementPour(SalleRequest req) {
        if (req.type() == TypeSalle.AMPHI) {
            if (req.departementId() != null) {
                throw ApiException.badRequest("Un amphi n'appartient à aucun département.");
            }
            return null;
        }
        if (req.departementId() == null) {
            throw ApiException.badRequest("Choisissez le département de la salle.");
        }
        return departements.findById(req.departementId())
                .orElseThrow(() -> ApiException.notFound("Département introuvable."));
    }

    private void verifierCodeLibre(String code, Long idActuel) {
        salles.findByCodeIgnoreCase(code)
                .filter(autre -> !autre.getId().equals(idActuel))
                .ifPresent(autre -> {
                    throw ApiException.conflict("Une salle porte déjà le code « " + code + " ».");
                });
    }

    private Salle trouver(Long id) {
        return salles.findById(id).orElseThrow(() -> ApiException.notFound("Salle introuvable."));
    }
}
