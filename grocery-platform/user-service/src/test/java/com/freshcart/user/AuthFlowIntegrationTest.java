package com.freshcart.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.freshcart.common.security.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test: real Spring context + real Spring Security filter chain + in-memory H2 (PostgreSQL mode).
 * Exercises registration, login, token validation, role-based access and the error responses end to end.
 */
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:userdb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class AuthFlowIntegrationTest {

    private static final String ADMIN_CODE = "FRESHCART-ADMIN-2026";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtUtil jwtUtil;

    private String registerJson(String username, String email, String role, String adminCode) {
        return "{\"username\":\"" + username + "\",\"email\":\"" + email + "\",\"password\":\"secret123\","
                + "\"fullName\":\"Test User\",\"role\":\"" + role + "\""
                + (adminCode == null ? "" : ",\"adminCode\":\"" + adminCode + "\"") + "}";
    }

    private void register(String username, String role, String adminCode) throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson(username, username + "@example.com", role, adminCode)))
                .andExpect(status().isCreated());
    }

    private String login(String username) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    // ---------------------------------------------------------------- registration
    @Test
    void register_customer_returns201_withoutPasswordInBody() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("reg_user", "reg_user@example.com", "CUSTOMER", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("reg_user"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void register_duplicateUsername_returns400() throws Exception {
        register("dup_user", "CUSTOMER", null);
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("dup_user", "other@example.com", "CUSTOMER", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Username already taken"));
    }

    @Test
    void register_invalidInput_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ab\",\"email\":\"not-an-email\",\"password\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(jsonPath("$.fieldErrors.username").exists());
    }

    @Test
    void register_malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void register_admin_requiresCorrectCode() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("sneaky", "sneaky@example.com", "ADMIN", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("sneaky", "sneaky@example.com", "ADMIN", "guess")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("real_admin", "real_admin@example.com", "ADMIN", ADMIN_CODE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    // ---------------------------------------------------------------- login
    @Test
    void login_wrongPassword_returns401() throws Exception {
        register("login_user", "CUSTOMER", null);
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"login_user\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid username or password"));
    }

    @Test
    void login_blankFields_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- protected endpoints
    @Test
    void protectedEndpoint_withoutToken_returns401Json() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void protectedEndpoint_withGarbageToken_returns401Invalid() throws Exception {
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid token"));
    }

    @Test
    void protectedEndpoint_withExpiredToken_returns401Expired() throws Exception {
        String expired = jwtUtil.generateToken("someone", "CUSTOMER", 1L, -10_000L);
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("expired")));
    }

    @Test
    void protectedEndpoint_withTokenSignedByAttacker_returns401() throws Exception {
        String forged = Jwts.builder().setSubject("admin").setIssuer(JwtUtil.ISSUER)
                .claim("role", "ADMIN").claim("userId", 1)
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor("AttackerSecretKeyAttackerSecretKey_123456".getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void me_withValidToken_returnsProfile() throws Exception {
        register("me_user", "CUSTOMER", null);
        String token = login("me_user");

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("me_user"));
    }

    // ---------------------------------------------------------------- role based access
    @Test
    void listUsers_isAdminOnly() throws Exception {
        register("plain_cust", "CUSTOMER", null);
        register("list_admin", "ADMIN", ADMIN_CODE);

        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + login("plain_cust")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + login("list_admin")))
                .andExpect(status().isOk());
    }

    @Test
    void customer_cannotReadAnotherUsersProfile_butAdminCan() throws Exception {
        register("owner_a", "CUSTOMER", null);
        register("owner_b", "CUSTOMER", null);
        register("prof_admin", "ADMIN", ADMIN_CODE);

        String bodyA = mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + login("owner_a")))
                .andReturn().getResponse().getContentAsString();
        long idA = objectMapper.readTree(bodyA).get("id").asLong();

        mockMvc.perform(get("/api/users/" + idA).header("Authorization", "Bearer " + login("owner_b")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/" + idA).header("Authorization", "Bearer " + login("owner_a")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/users/" + idA).header("Authorization", "Bearer " + login("prof_admin")))
                .andExpect(status().isOk());
    }

    @Test
    void unknownEndpoint_withToken_returns404Json() throws Exception {
        register("nf_user", "CUSTOMER", null);
        mockMvc.perform(get("/api/users/999999").header("Authorization", "Bearer " + login("nf_user")))
                .andExpect(status().isNotFound());
    }
}
