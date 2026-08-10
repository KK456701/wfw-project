package com.shanyan.common.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 工具类
 */
public class JwtUtil {

    // 签名密钥必须由运行环境提供，禁止写入代码库。
    private static final SecretKey SECRET_KEY = loadSecretKey();
    
    // 过期时间，设为 24 小时
    private static final long EXPIRATION = 24 * 60 * 60 * 1000L;

    private static SecretKey loadSecretKey() {
        String secret = System.getProperty("shanyan.jwt.secret");
        if (secret == null || secret.isBlank()) {
            secret = System.getenv("SHANYAN_JWT_SECRET");
        }
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("SHANYAN_JWT_SECRET must contain at least 32 bytes");
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 生成 Token
     * @param userId 用户 ID
     * @return token 字符串
     */
    public static String createToken(Long userId) {
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXPIRATION))
                .signWith(SECRET_KEY)
                .compact();
    }

    /**
     * 解析 Token 获取 claims
     */
    public static Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(SECRET_KEY)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * 从 Token 中安全地提取 userId，失败返回 null
     */
    public static Long getUserId(String token) {
        try {
            Claims claims = parseToken(token);
            return Long.valueOf(claims.getSubject());
        } catch (Exception e) {
            // Token 过期或被篡改时会抛出异常
            return null;
        }
    }
}
