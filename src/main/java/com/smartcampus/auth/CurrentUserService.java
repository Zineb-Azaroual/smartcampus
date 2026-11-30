package com.smartcampus.auth;

import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class CurrentUserService {

    private final LoginService loginService;
    private final SpringDataUserRepository users;

    public CurrentUserService(LoginService loginService, SpringDataUserRepository users) {
        this.loginService = loginService;
        this.users = users;
    }

    /** Utilisateur actif associé au jeton. Un compte désactivé perd l'accès immédiatement. */
    public Optional<CurrentUser> fromToken(String token) {
        return loginService.currentUser(token)
                .flatMap(users::findByEmail)
                .filter(UserEntity::isActive)
                .map(CurrentUser::of);
    }

    /** Extrait le jeton d'un en-tête « Bearer xxx », ou null. */
    public static String bearer(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        String token = header.substring("Bearer ".length()).trim();
        return token.isEmpty() ? null : token;
    }
}
