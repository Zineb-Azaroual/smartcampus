package com.smartcampus.reservation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** Réservations d'une salle dans un statut donné qui chevauchent [debut, fin[, hors excludeId. */
    @Query("""
            select r from Reservation r
            where r.salle.id = :salleId and r.statut = :statut
              and r.debut < :fin and r.fin > :debut and r.id <> :excludeId
            order by r.debut""")
    List<Reservation> findChevauchements(@Param("salleId") Long salleId,
                                         @Param("debut") LocalDateTime debut,
                                         @Param("fin") LocalDateTime fin,
                                         @Param("statut") StatutReservation statut,
                                         @Param("excludeId") Long excludeId);

    /** Toutes les réservations dans les statuts donnés qui chevauchent [debut, fin[. */
    @Query("""
            select r from Reservation r
            where r.statut in :statuts and r.debut < :fin and r.fin > :debut
            order by r.debut""")
    List<Reservation> findSurPeriode(@Param("debut") LocalDateTime debut,
                                     @Param("fin") LocalDateTime fin,
                                     @Param("statuts") Collection<StatutReservation> statuts);

    @Query("""
            select r from Reservation r
            where r.demandeur.id = :demandeurId and r.statut in :statuts
              and r.debut < :fin and r.fin > :debut
            order by r.debut""")
    List<Reservation> findDuDemandeurSurPeriode(@Param("demandeurId") Long demandeurId,
                                                @Param("debut") LocalDateTime debut,
                                                @Param("fin") LocalDateTime fin,
                                                @Param("statuts") Collection<StatutReservation> statuts);

    List<Reservation> findByDemandeurIdOrderByDebutDesc(Long demandeurId);

    List<Reservation> findByStatutOrderByDebutAsc(StatutReservation statut);

    @Query("""
            select r from Reservation r
            where r.statut = :statut and r.type = :type and r.groupe = :groupe
              and r.debut < :fin and r.fin > :debut
            order by r.debut""")
    List<Reservation> findCoursDuGroupe(@Param("groupe") String groupe,
                                        @Param("debut") LocalDateTime debut,
                                        @Param("fin") LocalDateTime fin,
                                        @Param("type") TypeReservation type,
                                        @Param("statut") StatutReservation statut);

    /** Réservations confirmées qui commencent dans la fenêtre et dont le rappel n'est pas parti. */
    List<Reservation> findByStatutAndRappelEnvoyeFalseAndDebutGreaterThanAndDebutLessThanEqual(
            StatutReservation statut, LocalDateTime apres, LocalDateTime jusqua);

    /** Marque le rappel comme envoyé ; renvoie 0 si un autre passage l'a déjà fait. */
    @Modifying
    @Query("update Reservation r set r.rappelEnvoye = true where r.id = :id and r.rappelEnvoye = false")
    int marquerRappelEnvoye(@Param("id") Long id);

    long countBySalleId(Long salleId);
}
