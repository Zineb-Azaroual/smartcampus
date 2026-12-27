package com.smartcampus.equipement;

import com.smartcampus.reservation.StatutReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface ReservationEquipementRepository extends JpaRepository<ReservationEquipement, Long> {

    /** Réservations d'un équipement dans un statut donné qui chevauchent [debut, fin[, hors excludeId. */
    @Query("""
            select r from ReservationEquipement r
            where r.equipement.id = :equipementId and r.statut = :statut
              and r.debut < :fin and r.fin > :debut and r.id <> :excludeId
            order by r.debut""")
    List<ReservationEquipement> findChevauchements(@Param("equipementId") Long equipementId,
                                                   @Param("debut") LocalDateTime debut,
                                                   @Param("fin") LocalDateTime fin,
                                                   @Param("statut") StatutReservation statut,
                                                   @Param("excludeId") Long excludeId);

    /**
     * Somme des quantités réservées sur [debut, fin[ pour un équipement et un statut donné.
     * Note : borne supérieure prudente pour les créneaux qui se chevauchent avec la plage demandée.
     */
    @Query("""
            select coalesce(sum(r.quantite), 0) from ReservationEquipement r
            where r.equipement.id = :equipementId and r.statut = :statut
              and r.debut < :fin and r.fin > :debut and r.id <> :excludeId""")
    long sumQuantiteChevauchements(@Param("equipementId") Long equipementId,
                                   @Param("debut") LocalDateTime debut,
                                   @Param("fin") LocalDateTime fin,
                                   @Param("statut") StatutReservation statut,
                                   @Param("excludeId") Long excludeId);

    /** Toutes les réservations dans les statuts donnés qui chevauchent [debut, fin[. */
    @Query("""
            select r from ReservationEquipement r
            where r.statut in :statuts and r.debut < :fin and r.fin > :debut
            order by r.debut""")
    List<ReservationEquipement> findSurPeriode(@Param("debut") LocalDateTime debut,
                                               @Param("fin") LocalDateTime fin,
                                               @Param("statuts") Collection<StatutReservation> statuts);

    /** Réservations futures ou en cours confirmées d'un équipement (utile avant réduction du stock total). */
    @Query("""
            select r from ReservationEquipement r
            where r.equipement.id = :equipementId and r.statut = :statut and r.fin > :maintenant
            order by r.debut""")
    List<ReservationEquipement> findActivesFutures(@Param("equipementId") Long equipementId,
                                                   @Param("statut") StatutReservation statut,
                                                   @Param("maintenant") LocalDateTime maintenant);

    List<ReservationEquipement> findByDemandeurIdOrderByDebutDesc(Long demandeurId);

    List<ReservationEquipement> findByStatutOrderByDebutAsc(StatutReservation statut);
}
