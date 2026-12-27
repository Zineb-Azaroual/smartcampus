package com.smartcampus.equipement;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EquipementRepository extends JpaRepository<Equipement, Long> {

    List<Equipement> findAllByOrderByCategorieAscNomAsc();

    List<Equipement> findByActifTrueOrderByCategorieAscNomAsc();

    Optional<Equipement> findByCodeIgnoreCase(String code);

    /**
     * Verrouille la ligne de l'équipement jusqu'à la fin de la transaction (SELECT ... FOR UPDATE).
     * Deux réservations simultanées sur le même équipement passent ainsi l'une après l'autre
     * dans le calcul du stock disponible sur le créneau.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Equipement e where e.id = :id")
    Optional<Equipement> findByIdForUpdate(@Param("id") Long id);
}
