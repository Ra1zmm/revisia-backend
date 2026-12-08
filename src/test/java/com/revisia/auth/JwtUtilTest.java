package com.revisia.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.jsonwebtoken.JwtException;

class JwtUtilTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-42";

    private static User user(long id, String role) {
        User u = new User("prof@revisia.fr", "hash", "Prof", role);
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }

    @Test
    void roundTripKeepsIdentityAndNormalizesRole() {
        JwtUtil jwt = new JwtUtil(SECRET, 60);
        AuthUser parsed = jwt.parse(jwt.generateToken(user(7, "enseignant")));
        assertEquals(7L, parsed.id());
        assertEquals("prof@revisia.fr", parsed.email());
        assertEquals(User.ENSEIGNANT, parsed.role());
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String token = new JwtUtil("another-secret-another-secret-another-1", 60).generateToken(user(1, "ETUDIANT"));
        assertThrows(JwtException.class, () -> new JwtUtil(SECRET, 60).parse(token));
    }

    @Test
    void rejectsExpiredToken() {
        JwtUtil expired = new JwtUtil(SECRET, -1);
        String token = expired.generateToken(user(1, "ETUDIANT"));
        assertThrows(JwtException.class, () -> expired.parse(token));
    }

    @Test
    void rejectsShortSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtUtil("court", 60));
    }

    @Test
    void roleNormalization() {
        assertEquals(User.ENSEIGNANT, User.normalizeRole("TEACHER"));
        assertEquals(User.ENSEIGNANT, User.normalizeRole("ROLE_ENSEIGNANT"));
        assertEquals(User.ETUDIANT, User.normalizeRole("etudiant"));
        assertEquals(User.ETUDIANT, User.normalizeRole("STUDENT"));
    }
}
