package com.smartcampus.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcampus.ai.AiServiceClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class AiConfig {

    @Bean
    public AiServiceClient aiServiceClient(
            @Value("${smartcampus.ai.base-url}") String baseUrl,
            @Value("${smartcampus.ai.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${smartcampus.ai.read-timeout-ms}") int readTimeoutMs,
            ObjectMapper objectMapper) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("smartcampus.ai.base-url must be configured.");
        }
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0) {
            throw new IllegalStateException("AI service timeouts must be positive.");
        }

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        RestClient restClient = RestClient.builder()
                .baseUrl(stripTrailingSlash(baseUrl.trim()))
                .requestFactory(requestFactory)
                .messageConverters(converters -> {
                    converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
                    converters.add(new MappingJackson2HttpMessageConverter(objectMapper));
                })
                .build();
        return new AiServiceClient(restClient);
    }

    private static String stripTrailingSlash(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        if (end == 0) {
            throw new IllegalStateException("smartcampus.ai.base-url must be a valid URL.");
        }
        return value.substring(0, end);
    }
}
