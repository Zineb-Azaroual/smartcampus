package com.smartcampus.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Toute l'API, sauf login et health, exige un jeton Bearer valide. */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String ATTRIBUTE = CurrentUser.class.getName();

    private final CurrentUserService currentUserService;

    public AuthInterceptor(CurrentUserService currentUserService) {
        this.currentUserService = currentUserService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String token = CurrentUserService.bearer(request.getHeader("Authorization"));
        Optional<CurrentUser> user = currentUserService.fromToken(token);
        if (user.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"Non authentifié.\"}");
            return false;
        }
        request.setAttribute(ATTRIBUTE, user.get());
        return true;
    }
}
