package com.smartcampus.notification.config;

import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.CurrentUserService;
import com.smartcampus.notification.service.impl.NotificationServiceImpl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.security.Principal;
import java.util.Arrays;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final String USER_QUEUE = "/user" + NotificationServiceImpl.USER_QUEUE;

    private final CurrentUserService currentUserService;
    private final String[] allowedOrigins;

    public WebSocketConfig(CurrentUserService currentUserService,
                           @Value("${smartcampus.websocket.allowed-origins:}") String allowedOrigins) {
        this.currentUserService = currentUserService;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Un seul point d'entrée, WebSocket natif. Même origine par défaut.
        var endpoint = registry.addEndpoint("/ws");
        if (allowedOrigins.length > 0) {
            endpoint.setAllowedOriginPatterns(allowedOrigins);
        }
    }

    /**
     * NT-07 : à la connexion STOMP, le client envoie « Authorization: Bearer <jeton> ».
     * La session est rattachée à l'id de l'utilisateur, ce qui permet l'envoi ciblé
     * (convertAndSendToUser). Sans jeton valide, la connexion est refusée.
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() == null) {
                    return message;
                }
                StompCommand command = accessor.getCommand();
                if (command == StompCommand.CONNECT) {
                    String token = CurrentUserService.bearer(accessor.getFirstNativeHeader("Authorization"));
                    CurrentUser user = currentUserService.fromToken(token)
                            .orElseThrow(() -> new MessageDeliveryException("Non authentifié."));
                    accessor.setUser(new UserIdPrincipal(String.valueOf(user.id())));
                } else if (command == StompCommand.SUBSCRIBE) {
                    // On ne peut s'abonner qu'à sa propre file
                    if (accessor.getUser() == null || !USER_QUEUE.equals(accessor.getDestination())) {
                        throw new MessageDeliveryException("Abonnement non autorisé.");
                    }
                } else if (command == StompCommand.SEND) {
                    throw new MessageDeliveryException("Envoi non autorisé.");
                }
                return message;
            }
        });
    }

    private record UserIdPrincipal(String name) implements Principal {
        @Override
        public String getName() {
            return name;
        }
    }
}
