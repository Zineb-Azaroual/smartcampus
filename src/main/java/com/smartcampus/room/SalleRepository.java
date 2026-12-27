package com.smartcampus.room;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SalleRepository extends JpaRepository<Salle, Long> {

    List<Salle> findAllByOrderByCodeAsc();

    Optional<Salle> findByCodeIgnoreCase(String code);

    /**
     * Verrouille la ligne de la salle jusqu'à la fin de la transaction (SELECT ... FOR UPDATE).
     * Deux réservations simultanées sur la même salle passent donc l'une après l'autre
     * dans la vérification de chevauchement (RG7).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Salle s where s.id = :id")
    Optional<Salle> findByIdForUpdate(@Param("id") Long id);
}
