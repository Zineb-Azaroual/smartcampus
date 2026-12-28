package com.smartcampus.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class AiConfigTest {

    @Test
    void applicationPropertiesExposeGatewayTimeoutDefaults() throws IOException {
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(reader);
        }

        assertThat(properties.getProperty("smartcampus.ai.connect-timeout-ms"))
                .isEqualTo("${SC_AI_CONNECT_TIMEOUT_MS:3000}");
        assertThat(properties.getProperty("smartcampus.ai.read-timeout-ms"))
                .isEqualTo("${SC_AI_READ_TIMEOUT_MS:70000}");
    }
}
