package com.freshcart.user.controller;

import com.freshcart.user.dto.UserResponse;
import com.freshcart.user.model.User;
import com.freshcart.user.repository.UserRepository;
import com.freshcart.user.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Protected endpoints - require a valid JWT (see security.SecurityConfig).
 * Used by order-service to fetch shipping address details when needed.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuthService authService;

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication authentication) {
        return userRepository.findByUsername(authentication.getName())
                .<ResponseEntity<?>>map(u -> ResponseEntity.ok(authService.toResponse(u)))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable("id") Long id, Authentication authentication) {
        return userRepository.findById(id)
                .<ResponseEntity<?>>map(u -> {
                    boolean admin = authentication.getAuthorities().stream()
                            .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
                    if (!admin && !u.getUsername().equals(authentication.getName())) {
                        throw new AccessDeniedException("You can only view your own profile");
                    }
                    return ResponseEntity.ok(authService.toResponse(u));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserResponse>> all() {
        List<UserResponse> users = userRepository.findAll().stream()
                .map(authService::toResponse).toList();
        return ResponseEntity.ok(users);
    }
}
