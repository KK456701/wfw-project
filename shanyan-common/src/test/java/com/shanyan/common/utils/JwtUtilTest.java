package com.shanyan.common.utils;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class JwtUtilTest {

    @BeforeAll
    static void configureSecret() {
        System.setProperty("shanyan.jwt.secret",
                "test-only-jwt-secret-with-at-least-32-bytes");
    }

    @AfterAll
    static void clearSecret() {
        System.clearProperty("shanyan.jwt.secret");
    }

    @Test
    void createsAndParsesSignedTokenWithRole() {
        String token = JwtUtil.createToken(1001L, "ADMIN");

        assertEquals(1001L, JwtUtil.getUserId(token));
        assertEquals("ADMIN", JwtUtil.getRole(token));
    }

    @Test
    void rejectsTamperedToken() {
        String token = JwtUtil.createToken(1001L, "USER");
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signatureStart)
                + replacement
                + token.substring(signatureStart + 1);

        assertNull(JwtUtil.getUserId(tampered));
    }
}
