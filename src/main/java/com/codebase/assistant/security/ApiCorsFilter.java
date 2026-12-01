package com.codebase.assistant.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * Runs first so that browser preflight requests are answered before the API key check,
 * and so that 401/429 responses still carry CORS headers.
 * Empty origin list = no browser page may call the API (curl and servers are not affected).
 */
@Component
@Order(1)
public class ApiCorsFilter extends CorsFilter {

    public ApiCorsFilter(@Value("${app.cors.allowed-origins:}") String rawOrigins) {
        super(source(rawOrigins));
    }

    private static UrlBasedCorsConfigurationSource source(String rawOrigins) {
        List<String> origins = Arrays.stream(rawOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();

        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST"));
        config.setAllowedHeaders(List.of("Content-Type", ApiKeyFilter.HEADER));
        config.setExposedHeaders(List.of("Retry-After"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
