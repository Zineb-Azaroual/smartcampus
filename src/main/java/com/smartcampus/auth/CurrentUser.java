package com.smartcampus.auth;

import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.UserEntity;

import java.util.Arrays;

/** Utilisateur authentifié de la requête en cours, lu depuis le jeton (jamais depuis l'URL). */
public record CurrentUser(Long id, String email, String prenom, String nom, Role role, String groupe) {

    public static CurrentUser of(UserEntity user) {
        return new CurrentUser(user.getId(), user.getEmail(), user.getPrenom(), user.getNom(),
                Role.valueOf(user.getRole()), user.getGroupe());
    }

    public boolean is(Role expected) {
        return role == expected;
    }

    /** Lève 403 si l'utilisateur n'a aucun des rôles demandés. */
    public void require(Role... allowed) {
        if (Arrays.stream(allowed).noneMatch(r -> r == role)) {
            throw ApiException.forbidden("Action non autorisée pour votre rôle.");
        }
    }
}
