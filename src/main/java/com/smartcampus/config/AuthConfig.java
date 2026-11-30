package com.smartcampus.config;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.PasswordHasher;
import com.smartcampus.auth.UserRepository;
import com.smartcampus.persistence.JpaUserRepositoryAdapter;
import com.smartcampus.persistence.SpringDataUserRepository;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AuthConfig {

    @Bean
    public UserRepository userRepository(
            SpringDataUserRepository repository) {
        return new JpaUserRepositoryAdapter(repository);
    }

    @Bean
    public PasswordHasher passwordHasher() {
        return new PasswordHasher();
    }

    @Bean
    public LoginService loginService(
            UserRepository userRepository,
            PasswordHasher passwordHasher) {
        return new LoginService(userRepository, passwordHasher);
    }

    // Le compte de démonstration (SC_DEMO_EMAIL / SC_DEMO_PASSWORD) est maintenant créé
    // par com.smartcampus.demo.DemoDataLoader, avec les autres comptes et les salles.
}