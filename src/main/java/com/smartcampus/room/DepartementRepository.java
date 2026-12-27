package com.smartcampus.room;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DepartementRepository extends JpaRepository<Departement, Long> {

    List<Departement> findAllByOrderByNomAsc();

    Optional<Departement> findByNomIgnoreCase(String nom);
}
