package danhvu.example.identity_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import danhvu.example.identity_service.repository.InvalidatedTokenRepository;
import danhvu.example.identity_service.repository.UserRepository;
import danhvu.example.identity_service.repository.PostRepository;
import danhvu.example.identity_service.repository.CommentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired InvalidatedTokenRepository invalidatedTokens;
    @Autowired PasswordEncoder passwords;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Value("${jwt.signerKey}") String signingKey;

    private static final String PASSWORD = "student-password-123";

    @Test
    void registrationHashesPasswordAndAssignsUserRole() throws Exception {
        String username = username();
        JsonNode data = register(username);
        assertThat(data.path("id").asText()).isNotBlank();
        assertThat(data.has("password")).isFalse();
        assertThat(data.path("roles").get(0).path("name").asText()).isEqualTo("USER");
        var stored = users.findByUsername(username).orElseThrow();
        assertThat(passwords.matches(PASSWORD, stored.getPassword())).isTrue();
        postJson("/users", Map.of("username", username, "password", PASSWORD), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value(1002));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"username\":\"abc\",\"password\":\"password123\"}",
        "{\"username\":\"validuser\",\"password\":\"short\"}",
        "{\"username\":\"validuser\",\"password\":\"password123\",\"email\":\"invalid\"}",
        "{\"username\":\"validuser\",\"password\":\"password123\",\"dob\":\"2099-01-01\"}"
    })
    void invalidRegistrationReturns400(String body) throws Exception {
        mvc.perform(post("/users").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("message").isNotEmpty());
    }

    @Test
    void loginUsesUserIdAndDoesNotCreateSession() throws Exception {
        String username = username();
        String id = register(username).path("id").asText();
        String token = login(username, PASSWORD);
        var claims = SignedJWT.parse(token).getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(id);
        assertThat(claims.getStringClaim("scope")).contains("ROLE_USER", "READ");
        getJson("/users/my-info", token).andExpect(status().isOk())
                .andExpect(jsonPath("data.id").value(id)).andExpect(cookie().doesNotExist("JSESSIONID"));
        postJson("/auth/log-in", Map.of("username", username, "password", PASSWORD), null)
                .andExpect(status().isOk()).andExpect(jsonPath("data.token").isNotEmpty());
        postJson("/auth/token", Map.of("username", username, "password", "wrong"), null)
                .andExpect(status().isUnauthorized());
        postJson("/auth/token", Map.of("username", username(), "password", "wrong"), null)
                .andExpect(status().isUnauthorized());
        getJson("/users/my-info", null).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("code").value(1006));
    }

    @Test
    void userCanOnlyEditOwnProfileAndCannotAssignRoles() throws Exception {
        String username = username();
        String ownId = register(username).path("id").asText();
        String otherId = register(username()).path("id").asText();
        String token = login(username, PASSWORD);
        putJson("/users/" + ownId, Map.of("email", "student@example.com"), token)
                .andExpect(status().isOk()).andExpect(jsonPath("data.email").value("student@example.com"));
        assertThat(passwords.matches(PASSWORD, users.findById(ownId).orElseThrow().getPassword())).isTrue();
        putJson("/users/" + otherId, Map.of("email", "changed@example.com"), token)
                .andExpect(status().isForbidden());
        assertThat(users.findById(otherId).orElseThrow().getEmail()).isNull();
        putJson("/users/" + ownId, Map.of("roles", new String[]{"ADMIN"}), token)
                .andExpect(status().isForbidden());
        getJson("/users", token).andExpect(status().isForbidden()).andExpect(jsonPath("code").value(1007));
        getJson("/roles", token).andExpect(status().isOk());
        postJson("/roles", Map.of("name", "UNAUTHORIZED_ROLE"), token).andExpect(status().isForbidden());
        getJson("/permissions", token).andExpect(status().isForbidden());
    }

    @Test
    void refreshRevokesOldTokenAndLoadsLatestRoles() throws Exception {
        String username = username();
        String id = register(username).path("id").asText();
        String token = login(username, PASSWORD);
        String admin = login("testadmin", "admin-password-123");
        putJson("/users/" + id, Map.of("roles", new String[]{"USER", "ADMIN"}), admin)
                .andExpect(status().isOk());
        String replacement = data(postJson("/auth/refresh", Map.of("token", token), null)
                .andExpect(status().isOk())).path("token").asText();
        assertThat(replacement).isNotEqualTo(token);
        assertThat(SignedJWT.parse(replacement).getJWTClaimsSet().getStringClaim("scope")).contains("ROLE_ADMIN");
        getJson("/users", replacement).andExpect(status().isOk());
        getJson("/users/my-info", token).andExpect(status().isUnauthorized());
        postJson("/auth/refresh", Map.of("token", token), null).andExpect(status().isUnauthorized());
        postJson("/auth/introspect", Map.of("token", token), null)
                .andExpect(status().isOk()).andExpect(jsonPath("data.valid").value(false));
    }

    @Test
    void expiredAccessTokenCanRefreshOnlyWithinRefreshWindow() throws Exception {
        String id = register(username()).path("id").asText();
        String expiredAccess = signedToken(id, 4000, signingKey);
        getJson("/users/my-info", expiredAccess).andExpect(status().isUnauthorized());
        postJson("/auth/refresh", Map.of("token", expiredAccess), null).andExpect(status().isOk());
        postJson("/auth/refresh", Map.of("token", signedToken(id, 40000, signingKey)), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutAlsoRevokesRefreshAfterAccessTokenExpires() throws Exception {
        String id = register(username()).path("id").asText();
        String token = signedToken(id, 4000, signingKey);
        postJson("/auth/logout", Map.of("token", token), null).andExpect(status().isOk());
        var claims = SignedJWT.parse(token).getJWTClaimsSet();
        var revoked = invalidatedTokens.findById(claims.getJWTID()).orElseThrow();
        assertThat(revoked.getExpiryTime().toInstant()).isAfter(Instant.now());
        postJson("/auth/refresh", Map.of("token", token), null).andExpect(status().isUnauthorized());
        postJson("/auth/logout", Map.of("token", token), null).andExpect(status().isOk());
    }

    @Test
    void logoutImmediatelyRejectsBearerToken() throws Exception {
        String username = username();
        register(username);
        String token = login(username, PASSWORD);
        postJson("/auth/logout", Map.of("token", token), null).andExpect(status().isOk());
        getJson("/users/my-info", token).andExpect(status().isUnauthorized());
        postJson("/auth/introspect", Map.of("token", token), null)
                .andExpect(jsonPath("data.valid").value(false));
    }

    @Test
    void malformedAndForgedTokensDoNotPassVerification() throws Exception {
        String id = register(username()).path("id").asText();
        for (String token : new String[]{"not.a.jwt", signedToken(id, 1, "x".repeat(64))}) {
            getJson("/users/my-info", token).andExpect(status().isUnauthorized());
            postJson("/auth/introspect", Map.of("token", token), null)
                    .andExpect(status().isOk()).andExpect(jsonPath("data.valid").value(false));
            postJson("/auth/refresh", Map.of("token", token), null).andExpect(status().isUnauthorized());
        }
        postJson("/auth/refresh", Map.of("token", ""), null).andExpect(status().isBadRequest());
    }

    @Test
    void onlyOneConcurrentRefreshCanConsumeAToken() throws Exception {
        String username = username();
        register(username);
        String token = login(username, PASSWORD);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> refresh = () -> postJson("/auth/refresh", Map.of("token", token), null)
                    .andReturn().getResponse().getStatus();
            var results = executor.invokeAll(java.util.List.of(refresh, refresh));
            assertThat(java.util.List.of(results.get(0).get(), results.get(1).get()))
                    .containsExactlyInAnyOrder(200, 401);
        }
    }

    @Test
    void deletedUserCannotRefresh() throws Exception {
        String username = username();
        String id = register(username).path("id").asText();
        String token = login(username, PASSWORD);
        mvc.perform(delete("/users/" + id).header("Authorization", "Bearer " + login("testadmin", "admin-password-123")))
                .andExpect(status().isOk());
        postJson("/auth/refresh", Map.of("token", token), null).andExpect(status().isUnauthorized());
    }

    @Test
    void corsPreflightOnlyAllowsConfiguredOrigins() throws Exception {
        mvc.perform(options("/users/my-info").header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
        mvc.perform(options("/users/my-info").header("Origin", "https://unknown.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void socialPostsStillUseAuthenticatedUserId() throws Exception {
        String username = username();
        String id = register(username).path("id").asText();
        String token = login(username, PASSWORD);
        postJson("/posts", Map.of("content", "Hello SocialX"), token).andExpect(status().isOk())
                .andExpect(jsonPath("data.username").value(username));
        getJson("/posts/user/" + username, token).andExpect(status().isOk())
                .andExpect(jsonPath("data[0].content").value("Hello SocialX"));
        assertThat(SignedJWT.parse(token).getJWTClaimsSet().getSubject()).isEqualTo(id);
    }

    @Test
    void adminCanManagePermissionsAndRejectsUnknownPermission() throws Exception {
        String admin = login("testadmin", "admin-password-123");
        String permission = "READ_" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
        postJson("/permissions", Map.of("name", permission), admin).andExpect(status().isOk());
        postJson("/roles", Map.of("name", "MODERATOR_" + permission.substring(5, 13), "permissions", new String[]{permission}), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("data.permissions[0].name").value(permission));
        postJson("/roles", Map.of("name", "MISSING_PERMISSION_ROLE", "permissions", new String[]{"NOT_EXISTING"}), admin)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value(1014));
    }

    @Test
    void adminWithSeveralAuthoritiesCanModeratePostsAndComments() throws Exception {
        String author = username();
        String authorId = register(author).path("id").asText();
        String authorToken = login(author, PASSWORD);
        postJson("/posts", Map.of("content", "Moderation example"), authorToken).andExpect(status().isOk());
        long postId = posts.findAllByUser_UsernameOrderByCreatedAtDesc(author).getFirst().getId();
        postJson("/comments/post/" + postId, Map.of("text", "A comment"), authorToken).andExpect(status().isOk());
        long commentId = comments.findAllByPostIdOrderByCreatedAtDesc(postId).getFirst().getId();
        postJson("/likes/post/" + postId, Map.of(), authorToken).andExpect(status().isOk()).andExpect(jsonPath("data").value("Liked"));
        postJson("/likes/post/" + postId, Map.of(), authorToken).andExpect(status().isOk()).andExpect(jsonPath("data").value("Unliked"));
        postJson("/comments/like/" + commentId, Map.of(), authorToken).andExpect(status().isOk());
        postJson("/comments/like/" + commentId, Map.of(), authorToken).andExpect(status().isOk());

        String outsider = username();
        register(outsider);
        String outsiderToken = login(outsider, PASSWORD);
        mvc.perform(delete("/comments/" + commentId).header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/posts/" + postId).header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        String adminToken = login("testadmin", "admin-password-123");
        String moderator = username();
        String moderatorId = register(moderator).path("id").asText();
        putJson("/users/" + moderatorId, Map.of("roles", new String[]{"ADMIN", "USER"}), adminToken).andExpect(status().isOk());
        String moderatorToken = login(moderator, PASSWORD);
        assertThat(SignedJWT.parse(moderatorToken).getJWTClaimsSet().getStringClaim("scope")).contains("ROLE_ADMIN", "READ");
        mvc.perform(delete("/comments/" + commentId).header("Authorization", "Bearer " + moderatorToken))
                .andExpect(status().isOk());
        mvc.perform(delete("/posts/" + postId).header("Authorization", "Bearer " + moderatorToken))
                .andExpect(status().isOk());
    }

    @Test
    void passwordByteLimitAndInvalidProfileInputReturn400() throws Exception {
        postJson("/users", Map.of("username", username(), "password", "é".repeat(50)), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value(1004));
        String username = username();
        String id = register(username).path("id").asText();
        String token = login(username, PASSWORD);
        putJson("/users/" + id, Map.of("username", "    "), token).andExpect(status().isBadRequest());
        putJson("/users/" + id, Map.of("password", "short"), token).andExpect(status().isBadRequest());
        putJson("/users/" + id, Map.of("password", "é".repeat(50)), token).andExpect(status().isBadRequest());
        assertThat(passwords.matches(PASSWORD, users.findById(id).orElseThrow().getPassword())).isTrue();
    }

    @Test
    void apiDocsAndHttpErrorsReturnExpectedStatus() throws Exception {
        getJson("/v3/api-docs", null).andExpect(status().isOk()).andExpect(jsonPath("openapi").exists());
        mvc.perform(post("/auth/token").contentType(MediaType.APPLICATION_JSON).content("{bad json"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value(5001));
        String username = username();
        register(username);
        String token = login(username, PASSWORD);
        getJson("/does-not-exist", token).andExpect(status().isNotFound());
    }

    private JsonNode register(String username) throws Exception {
        return data(postJson("/users", Map.of("username", username, "password", PASSWORD), null)
                .andExpect(status().isOk()));
    }

    private String login(String username, String password) throws Exception {
        return data(postJson("/auth/token", Map.of("username", username, "password", password), null)
                .andExpect(status().isOk())).path("token").asText();
    }

    private ResultActions postJson(String path, Object body, String token) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    private ResultActions putJson(String path, Object body, String token) throws Exception {
        return mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + token)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions getJson(String path, String token) throws Exception {
        var request = get(path);
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    private String signedToken(String userId, long ageSeconds, String key) throws Exception {
        Instant issued = Instant.now().minusSeconds(ageSeconds);
        var claims = new JWTClaimsSet.Builder().subject(userId).issuer("socialx")
                .issueTime(Date.from(issued)).expirationTime(Date.from(issued.plusSeconds(3600)))
                .jwtID(UUID.randomUUID().toString()).claim("scope", "ROLE_USER ROLE_READ").build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), claims);
        token.sign(new MACSigner(key.getBytes(StandardCharsets.UTF_8)));
        return token.serialize();
    }

    private String username() {
        return "student_" + UUID.randomUUID().toString().replace("-", "");
    }
}
