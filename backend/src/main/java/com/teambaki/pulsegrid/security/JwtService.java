package com.teambaki.pulsegrid.security;

import com.teambaki.pulsegrid.entity.Role;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Stateless HS256 JWT issuer and validator backed by standard JDK HMAC-SHA256.
 */
@Service
public class JwtService {

    private static final String HEADER_JSON = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private final byte[] secretBytes;
    private final long expirationMs;
    private final ObjectMapper objectMapper;

    public JwtService(
        @Value("${pulsegrid.jwt.secret}") String secret,
        @Value("${pulsegrid.jwt.expiration-ms:86400000}") long expirationMs,
        ObjectMapper objectMapper
    ) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationMs = expirationMs;
        this.objectMapper = objectMapper;
    }

    public String generateToken(Long userId, String email, Role role) {
        long nowSec = Instant.now().getEpochSecond();
        long expSec = nowSec + (expirationMs / 1000L);
        Map<String, Object> payload = Map.of(
            "sub", email,
            "uid", userId,
            "role", role.name(),
            "iat", nowSec,
            "exp", expSec
        );
        String headerB64 = encodeUrl(HEADER_JSON.getBytes(StandardCharsets.UTF_8));
        String payloadJson = objectMapper.writeValueAsString(payload);
        String payloadB64 = encodeUrl(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = headerB64 + "." + payloadB64;
        String sigB64 = encodeUrl(hmacSha256(signingInput));
        return signingInput + "." + sigB64;
    }

    public JwtClaims parseAndValidate(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed JWT");
        }
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = hmacSha256(signingInput);
        byte[] actualSig = Base64.getUrlDecoder().decode(parts[2]);
        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new IllegalArgumentException("Invalid JWT signature");
        }

        String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        Map<String, Object> claims = objectMapper.readValue(payloadJson, new TypeReference<>() {});
        long exp = ((Number) claims.get("exp")).longValue();
        if (Instant.now().getEpochSecond() >= exp) {
            throw new IllegalArgumentException("JWT expired");
        }
        String email = String.valueOf(claims.get("sub"));
        long userId = ((Number) claims.get("uid")).longValue();
        Role role = Role.valueOf(String.valueOf(claims.get("role")));
        return new JwtClaims(userId, email, role);
    }

    private byte[] hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256", ex);
        }
    }

    private static String encodeUrl(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record JwtClaims(Long userId, String email, Role role) {}
}
