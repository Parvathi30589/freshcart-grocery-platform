package com.freshcart.user;

import com.freshcart.common.security.JwtUtil;
import com.freshcart.user.dto.LoginRequest;
import com.freshcart.user.dto.RegisterRequest;
import com.freshcart.user.dto.UserResponse;
import com.freshcart.user.model.User;
import com.freshcart.user.repository.UserRepository;
import com.freshcart.user.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for AuthService - covers registration validation and login
 * credential checking (Task: "Write unit and integration test cases").
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AuthService authService;

    private final BCryptPasswordEncoder realEncoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() throws Exception {
        // inject real encoder + jwtUtil via reflection since @InjectMocks won't wire non-mock beans
        var encoderField = AuthService.class.getDeclaredField("passwordEncoder");
        encoderField.setAccessible(true);
        encoderField.set(authService, realEncoder);

        var jwtField = AuthService.class.getDeclaredField("jwtUtil");
        jwtField.setAccessible(true);
        jwtField.set(authService, new JwtUtil());
    }

    @Test
    void register_throwsWhenUsernameTaken() {
        RegisterRequest req = new RegisterRequest();
        req.setUsername("jaya");
        req.setEmail("jaya@example.com");
        req.setPassword("secret123");

        when(userRepository.existsByUsername("jaya")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> authService.register(req));
    }

    @Test
    void register_succeedsAndHashesPassword() {
        RegisterRequest req = new RegisterRequest();
        req.setUsername("jaya");
        req.setEmail("jaya@example.com");
        req.setPassword("secret123");
        req.setFullName("Jaya Haindavi");

        when(userRepository.existsByUsername("jaya")).thenReturn(false);
        when(userRepository.existsByEmail("jaya@example.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);
            return u;
        });

        UserResponse response = authService.register(req);

        assertEquals("jaya", response.getUsername());
        assertEquals("CUSTOMER", response.getRole());
    }

    @Test
    void login_failsWithWrongPassword() {
        User existing = new User();
        existing.setId(1L);
        existing.setUsername("jaya");
        existing.setPassword(realEncoder.encode("correctPassword"));
        existing.setRole("CUSTOMER");

        when(userRepository.findByUsername("jaya")).thenReturn(Optional.of(existing));

        LoginRequest req = new LoginRequest();
        req.setUsername("jaya");
        req.setPassword("wrongPassword");

        assertThrows(IllegalArgumentException.class, () -> authService.login(req));
    }

    // ------------------------------------------------------------------ extra cases
    private RegisterRequest request(String username, String email) {
        RegisterRequest req = new RegisterRequest();
        req.setUsername(username);
        req.setEmail(email);
        req.setPassword("secret123");
        return req;
    }

    @Test
    void register_throwsWhenEmailTaken() {
        when(userRepository.existsByUsername("jaya")).thenReturn(false);
        when(userRepository.existsByEmail("jaya@example.com")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> authService.register(request("jaya", "jaya@example.com")));
    }

    @Test
    void register_storesBCryptHashNotPlainPassword() {
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.register(request("jaya", "jaya@example.com"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        String stored = captor.getValue().getPassword();
        assertNotEquals("secret123", stored);
        assertTrue(stored.startsWith("$2"), "expected a BCrypt hash");
        assertTrue(realEncoder.matches("secret123", stored));
    }

    @Test
    void register_adminWithoutCode_isForbidden() {
        RegisterRequest req = request("boss", "boss@example.com");
        req.setRole("ADMIN");

        assertThrows(AccessDeniedException.class, () -> authService.register(req));
        verify(userRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void register_adminWithWrongCode_isForbidden() {
        RegisterRequest req = request("boss", "boss@example.com");
        req.setRole("ADMIN");
        req.setAdminCode("WRONG");

        assertThrows(AccessDeniedException.class, () -> authService.register(req));
    }

    @Test
    void register_adminWithCorrectCode_succeeds() {
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(9L);
            return u;
        });
        RegisterRequest req = request("boss", "boss@example.com");
        req.setRole("admin");
        req.setAdminCode("FRESHCART-ADMIN-2026");

        assertEquals("ADMIN", authService.register(req).getRole());
    }

    @Test
    void register_unknownRole_isRejected() {
        RegisterRequest req = request("x", "x@example.com");
        req.setRole("SUPERUSER");

        assertThrows(IllegalArgumentException.class, () -> authService.register(req));
    }

    @Test
    void login_succeedsAndIssuesValidToken() {
        User existing = new User();
        existing.setId(5L);
        existing.setUsername("jaya");
        existing.setPassword(realEncoder.encode("secret123"));
        existing.setRole("CUSTOMER");
        when(userRepository.findByUsername("jaya")).thenReturn(Optional.of(existing));

        LoginRequest req = new LoginRequest();
        req.setUsername("jaya");
        req.setPassword("secret123");

        var response = authService.login(req);

        JwtUtil jwt = new JwtUtil();
        assertTrue(jwt.isTokenValid(response.getToken()));
        assertEquals("jaya", jwt.extractUsername(response.getToken()));
        assertEquals("CUSTOMER", response.getRole());
        assertEquals(5L, response.getUserId());
    }

    @Test
    void login_unknownUser_usesSameMessageAsWrongPassword() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());
        LoginRequest req = new LoginRequest();
        req.setUsername("ghost");
        req.setPassword("whatever");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> authService.login(req));
        assertEquals("Invalid username or password", ex.getMessage(), "must not reveal whether the user exists");
    }
}
