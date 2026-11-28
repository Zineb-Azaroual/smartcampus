package com.smartcampus.config;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.PasswordHasher;
import com.smartcampus.auth.UserRepository;
import com.smartcampus.persistence.JpaUserRepositoryAdapter;
import com.smartcampus.persistence.SpringDataUserRepository;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.CommandLineRunner;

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

    @Bean
    public CommandLineRunner initDemoUser(UserRepository userRepository,
                                          LoginService loginService) {
        return args -> {
            String email = System.getenv().getOrDefault(
                    "SC_DEMO_EMAIL", "etudiant@smartcampus.ma");

            String password = System.getenv().getOrDefault(
                    "SC_DEMO_PASSWORD", "Campus2026!");

            if (userRepository.findByEmail(email).isEmpty()) {
                loginService.register(email, password, "STUDENT");
                System.out.println("Compte de démonstration créé.");
            } else {
                System.out.println("Compte de démonstration déjà existant.");
            }
        };
    }
}