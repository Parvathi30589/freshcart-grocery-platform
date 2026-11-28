package com.freshcart.user.service;

import com.freshcart.common.security.JwtUtil;
import com.freshcart.user.dto.*;
import com.freshcart.user.model.User;
import com.freshcart.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    /** Shared secret needed to create ADMIN accounts (configurable via ADMIN_SIGNUP_CODE). */
    @Value("${app.admin-registration-code:FRESHCART-ADMIN-2026}")
    private String adminRegistrationCode = "FRESHCART-ADMIN-2026";

    public UserResponse register(RegisterRequest req) {
        if (userRepository.existsByUsername(req.getUsername())) {
            throw new IllegalArgumentException("Username already taken");
        }
        if (userRepository.existsByEmail(req.getEmail())) {
            throw new IllegalArgumentException("Email already registered");
        }
        User user = new User();
        user.setUsername(req.getUsername());
        user.setEmail(req.getEmail());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setFullName(req.getFullName());
        user.setAddress(req.getAddress());
        user.setRole(resolveRole(req));

        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    private String resolveRole(RegisterRequest req) {
        String role = req.getRole() == null || req.getRole().isBlank() ? "CUSTOMER" : req.getRole().trim().toUpperCase();
        switch (role) {
            case "CUSTOMER":
                return role;
            case "ADMIN":
                if (req.getAdminCode() == null || !adminRegistrationCode.equals(req.getAdminCode())) {
                    throw new AccessDeniedException("A valid admin registration code is required to create an ADMIN account");
                }
                return role;
            default:
                throw new IllegalArgumentException("Role must be CUSTOMER or ADMIN");
        }
    }

    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByUsername(req.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("Invalid username or password"));

        if (!passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Invalid username or password");
        }

        String token = jwtUtil.generateToken(user.getUsername(), user.getRole(), user.getId());
        return new AuthResponse(token, user.getUsername(), user.getRole(), user.getId());
    }

    public UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(),
                user.getFullName(), user.getAddress(), user.getRole());
    }
}
