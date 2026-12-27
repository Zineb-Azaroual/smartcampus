package com.smartcampus.notification.web;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.common.ApiException;
import com.smartcampus.notification.service.NotificationService;
import com.smartcampus.notification.web.dto.NotificationDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * NT-06 : l'utilisateur est lu depuis le jeton, jamais depuis l'URL.
 * (Les anciennes routes /user/{userId} et /test-send/{userId} permettaient de lire ou
 * d'envoyer les notifications de n'importe qui ; elles sont supprimées.)
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/me")
    public List<NotificationDto> mine(CurrentUser user) {
        return notificationService.latestForUser(user.id()).stream()
                .map(NotificationDto::of)
                .toList();
    }

    @PostMapping("/{id}/lu")
    public ResponseEntity<Void> markRead(CurrentUser user, @PathVariable Long id) {
        if (!notificationService.markRead(user.id(), id)) {
            throw ApiException.notFound("Notification introuvable.");
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/tout-lu")
    public Map<String, Integer> markAllRead(CurrentUser user) {
        return Map.of("marquees", notificationService.markAllRead(user.id()));
    }
}
