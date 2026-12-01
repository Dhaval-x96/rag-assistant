package com.codebase.assistant.security;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/** Writes a small JSON error body from a servlet filter (filters run before Spring MVC). */
final class ErrorResponses {

    private ErrorResponses() {
    }

    /** {@code message} must be a fixed text without quotes; it is not JSON-escaped. */
    static void write(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
