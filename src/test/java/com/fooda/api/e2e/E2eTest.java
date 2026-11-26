package com.fooda.api.e2e;

import com.fooda.api.TestcontainersConfiguration;
import com.fooda.api.catalog.application.service.CatalogSeed;
import com.fooda.api.shared.infrastructure.RunAs;
import com.fooda.api.support.CapturingEmailSender;
import com.fooda.api.support.Db;
import com.fooda.api.user.application.port.out.PasswordHasher;
import com.fooda.api.user.application.port.out.UserRepository;
import com.fooda.api.user.domain.Role;
import com.fooda.api.user.domain.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.admin.email=e2e-admin@test.com", "app.admin.password=admin-pass-123"})
@Import({TestcontainersConfiguration.class, E2eMail.class})
abstract class E2eTest {

    @Autowired protected CapturingEmailSender mail;

    static final String ADMIN_EMAIL = "e2e-admin@test.com";
    static final String USER_EMAIL = "e2e-user@test.com";
    static final String PASSWORD = "admin-pass-123";

    @LocalServerPort protected int port;
    @Autowired UserRepository users;
    @Autowired PasswordHasher hasher;
    @Autowired JdbcTemplate jdbc;
    @Autowired CatalogSeed seed;

    protected Api admin;
    protected Api user;
    protected Api anonymous;

    @BeforeEach
    void setUpSessions() {
        User adminUser = upsert(ADMIN_EMAIL, "Admin", Role.ADMIN);
        upsert(USER_EMAIL, "User", Role.USER);
        RunAs.user(adminUser.id().value(), seed::seedIfEmpty);
        admin = login(ADMIN_EMAIL);
        user = login(USER_EMAIL);
        anonymous = new Api(port);
    }

    @AfterEach
    void cleanDb() {
        Db.reset(jdbc);
    }

    private User upsert(String email, String name, Role role) {
        String hash = hasher.hash(PASSWORD);
        return users.save(users.findByEmail(email)
                .map(u -> u.withPasswordHash(hash).withRole(role).withActive(true))
                .orElseGet(() -> new User(null, email, name, hash, role, true, true)));
    }

    private Api login(String email) {
        Api api = new Api(port);
        Api.Response r = api.post("/api/auth/login", Map.of("email", email, "password", PASSWORD));
        if (r.status() != 200) throw new IllegalStateException("login " + email + " -> " + r.status() + " " + r.raw());
        api.bearer(r.json().get("accessToken").asText());
        return api;
    }
}
