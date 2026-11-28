package com.freshcart.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One consistent JSON error shape for every service:
 * { timestamp, status, reason, error, path, [fieldErrors] }
 * ("error" carries the human-readable message, which is what the web UI displays.)
 */
public final class ApiErrors {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ApiErrors() { }

    public static Map<String, Object> body(int status, String message, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("timestamp", Instant.now().toString());
        m.put("status", status);
        HttpStatus hs = HttpStatus.resolve(status);
        m.put("reason", hs == null ? "Error" : hs.getReasonPhrase());
        m.put("error", message);
        m.put("path", path);
        return m;
    }

    /** Writes the JSON error directly to a servlet response (used by security handlers/filters). */
    public static void write(HttpServletResponse response, int status, String message, String path) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(MAPPER.writeValueAsString(body(status, message, path)));
    }
}
