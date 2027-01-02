package com.example.novaledger.auth.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class JwtTokenProvider {

    private static final String CLAIM_TYPE = "typ";
    private static final String TYPE_REFRESH = "refresh";
    private static final String CLAIM_ACCESS_JTI = "atj";

    private final Key key;
    private final long accessTokenExpiration;
    private final long refreshTokenExpiration;

    public JwtTokenProvider(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration}") long accessTokenExpiration,
            @Value("${jwt.refresh-expiration}") long refreshTokenExpiration
    ) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        this.accessTokenExpiration = accessTokenExpiration;
        this.refreshTokenExpiration = refreshTokenExpiration;

        log.info("JWT config loaded. accessTokenExpiration={} ms, refreshTokenExpiration={} ms, secretLoaded={}",
                accessTokenExpiration,
                refreshTokenExpiration,
                secret != null && secret.length() >= 32
        );
    }

    /** access token 效期（秒），登入 Cookie 的 maxAge 與它一致。 */
    public int getAccessTokenExpirationSeconds() {
        return (int) (accessTokenExpiration / 1000);
    }

    public String generateAccessToken(Long userId, String username, Long tenantId, List<String> roles) {
        return generateAccessToken(userId, username, tenantId, roles, null);
    }

    /**
     * @param passwordVersion 密碼雜湊的指紋（{@link #passwordVersion}）；改密碼後指紋不同，舊 token 即失效
     */
    public String generateAccessToken(Long userId, String username, Long tenantId, List<String> roles,
                                      String passwordVersion) {
        return Jwts.builder()
                .claim("pwv", passwordVersion)
                .setId(UUID.randomUUID().toString())
                .setSubject(String.valueOf(userId))
                .claim("username", username)
                .claim("tenantId", tenantId)
                .claim("roles", roles)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + accessTokenExpiration))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /** 密碼雜湊的 SHA-256 前 16 碼，放進 token 用來偵測改密碼；不暴露雜湊本身。 */
    public static String passwordVersion(String passwordHash) {
        return passwordVersion(passwordHash, 0);
    }

    /** 加上停用次數；次數為 0 時與舊指紋相同，既有 token 不受影響。 */
    public static String passwordVersion(String passwordHash, Integer tokenVersion) {
        int version = tokenVersion == null ? 0 : tokenVersion;
        String input = version == 0 ? String.valueOf(passwordHash) : passwordHash + ":" + version;
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest, 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String getPasswordVersion(String token) {
        return getClaims(token).get("pwv", String.class);
    }

    /** 換帳本用：只改 tenantId；jti 與到期時間不變，登出時一起作廢，也不延長登入時效。 */
    public String reissueWithTenant(String token, Long tenantId) {
        Claims claims = getClaims(token);
        claims.put("tenantId", tenantId);
        return Jwts.builder()
                .setClaims(claims)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public Long getTenantId(String token) {
        Object tenantId = getClaims(token).get("tenantId");
        if (tenantId == null) return null;
        if (tenantId instanceof Long l) return l;
        if (tenantId instanceof Integer i) return i.longValue();
        return Long.valueOf(tenantId.toString());
    }

    /**
     * @param passwordVersion 同 access token，改密碼後 refresh token 失效
     * @param accessJti       配對的 access token jti；登出時 access token 進黑名單，配對的 refresh token 一起失效
     */
    public String generateRefreshToken(Long userId, String passwordVersion, String accessJti) {
        return Jwts.builder()
                .setId(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TYPE_REFRESH)
                .claim("pwv", passwordVersion)
                .claim(CLAIM_ACCESS_JTI, accessJti)
                .setSubject(String.valueOf(userId))
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + refreshTokenExpiration))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public boolean isRefreshToken(String token) {
        return TYPE_REFRESH.equals(getClaims(token).get(CLAIM_TYPE, String.class));
    }

    public String getAccessJti(String token) {
        return getClaims(token).get(CLAIM_ACCESS_JTI, String.class);
    }

    public boolean validateToken(String token) {
        try {
            getClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("JWT validation failed: {}", e.getMessage());  // 加這行
            return false;
        }
    }

    public Claims getClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public String getUsername(String token) {
        return getClaims(token).get("username", String.class);
    }

    public Long getUserId(String token) {
        return Long.valueOf(getClaims(token).getSubject());
    }

    @SuppressWarnings("unchecked")
    public List<String> getRoles(String token) {
        return getClaims(token).get("roles", List.class);
    }

    public String getJti(String token) {
        return getClaims(token).getId();
    }

    public long getRemainingSeconds(String token) {
        Date expiration = getClaims(token).getExpiration();

        if (expiration == null) {
            return 0;
        }

        long remainingMillis = expiration.getTime() - System.currentTimeMillis();
        long remainingSeconds = remainingMillis / 1000;

        return Math.max(remainingSeconds, 0);
    }
}