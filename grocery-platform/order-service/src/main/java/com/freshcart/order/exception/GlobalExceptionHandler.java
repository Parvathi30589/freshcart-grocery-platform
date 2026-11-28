package com.freshcart.order.exception;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(OrderProcessingException.class)
    public ResponseEntity<Map<String, String>> handleOrderProcessing(OrderProcessingException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }

    /**
     * A downstream service (product / inventory) failed or is unreachable.
     * 4xx from downstream are passed through with a clean message; 5xx / connection failures become 503.
     */
    @ExceptionHandler(feign.FeignException.class)
    public ResponseEntity<Map<String, String>> handleDownstream(feign.FeignException ex) {
        int status = ex.status();
        if (status >= 400 && status < 500) {
            HttpStatus hs = HttpStatus.resolve(status);
            String msg = status == 404 ? "Requested product or stock record was not found"
                    : "Downstream service rejected the request (" + status + ")";
            return ResponseEntity.status(hs == null ? HttpStatus.BAD_GATEWAY : hs).body(Map.of("error", msg));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "A required service is temporarily unavailable. Please retry shortly."));
    }
}
