package com.smartcampus.reservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AlerteDisponibiliteRepository extends JpaRepository<AlerteDisponibilite, Long> {

    /** Alertes sur la salle dont le créneau chevauche [debut, fin[. */
    List<AlerteDisponibilite> findBySalleIdAndDebutLessThanAndFinGreaterThan(Long salleId, LocalDateTime fin,
                                                                             LocalDateTime debut);

    List<AlerteDisponibilite> findByUtilisateurIdAndFinGreaterThanOrderByDebutAsc(Long utilisateurId,
                                                                                  LocalDateTime apres);

    long countByUtilisateurIdAndFinGreaterThan(Long utilisateurId, LocalDateTime apres);

    Optional<AlerteDisponibilite> findByIdAndUtilisateurId(Long id, Long utilisateurId);
}
