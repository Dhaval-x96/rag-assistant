package com.codebase.assistant.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

/**
 * Every request must send a valid key in the {@code X-API-Key} header.
 * Keys come from {@code app.api-keys} (comma-separated, env var APP_API_KEYS).
 * Fails closed: with no keys configured every request gets 503.
 */
@Component
@Order(2)
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";

    /** Request attribute holding a non-secret client id ("client-0", "client-1", ...). */
    public static final String CLIENT_ATTRIBUTE = "rag.client";

    private static final Logger log = LoggerFactory.getLogger(ApiKeyFilter.class);

    private final List<byte[]> keys;

    public ApiKeyFilter(@Value("${app.api-keys:}") String rawKeys) {
        this.keys = Arrays.stream(rawKeys.split(","))
                .map(String::trim)
                .filter(key -> !key.isEmpty())
                .map(key -> key.getBytes(StandardCharsets.UTF_8))
                .toList();
        if (keys.isEmpty()) {
            log.warn("app.api-keys is empty: every request will be rejected with 503");
        }
    }

    /** Browser preflight requests never carry custom headers; CORS handles them. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.OPTIONS.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (keys.isEmpty()) {
            ErrorResponses.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "API keys are not configured");
            return;
        }

        int index = findKey(request.getHeader(HEADER));
        if (index < 0) {
            ErrorResponses.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Missing or invalid API key");
            return;
        }

        request.setAttribute(CLIENT_ATTRIBUTE, "client-" + index);
        filterChain.doFilter(request, response);
    }

    /** Compares against every key with a constant-time check, so timing does not reveal a match. */
    private int findKey(String given) {
        if (given == null) {
            return -1;
        }
        byte[] givenBytes = given.getBytes(StandardCharsets.UTF_8);
        int match = -1;
        for (int i = 0; i < keys.size(); i++) {
            if (MessageDigest.isEqual(keys.get(i), givenBytes)) {
                match = i;
            }
        }
        return match;
    }
}
