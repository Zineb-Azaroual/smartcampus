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

    // Le premier compte administrateur est créé par InitialisationCampus (SC_ADMIN_EMAIL / SC_ADMIN_PASSWORD).
}