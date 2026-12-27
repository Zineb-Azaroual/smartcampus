package com.smartcampus.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    /** Heure du serveur (fuseau du campus). Injectée pour pouvoir la fixer dans les tests. */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
