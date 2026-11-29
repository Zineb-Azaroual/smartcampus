package com.smartcampus.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SpringDataUserRepository
        extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByEmail(String email);

    List<UserEntity> findByRoleAndActiveTrue(String role);

    List<UserEntity> findByRoleAndGroupeAndActiveTrue(String role, String groupe);

    List<UserEntity> findAllByOrderByRoleAscNomAscPrenomAsc();
}
