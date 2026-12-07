package app.pequenos.passos.api.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AccessTokenService {
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long ACCESS_TOKEN_SECONDS = 900;
    private static final long REFRESH_TOKEN_SECONDS = 2_592_000;
    private final ObjectMapper objectMapper;
    private final SecretKey signingKey;

    public AccessTokenService(ObjectMapper objectMapper, @Value("${security.jwt.secret}") String encodedSecret) {
        this.objectMapper = objectMapper;
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(encodedSecret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("SECURITY_JWT_SECRET deve ser uma chave Base64 válida.");
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("SECURITY_JWT_SECRET deve conter pelo menos 256 bits.");
        }
        this.signingKey = new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    public IssuedAccessToken issueAccessToken(UUID accountId) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(ACCESS_TOKEN_SECONDS);
        try {
            String header = encode(objectMapper.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT")));
            String payload = encode(objectMapper.writeValueAsBytes(Map.of(
                    "iss", "pequenos-passos-api",
                    "sub", accountId.toString(),
                    "iat", now.getEpochSecond(),
                    "exp", expiresAt.getEpochSecond(),
                    "jti", UUID.randomUUID().toString())));
            String content = header + "." + payload;
            return new IssuedAccessToken(content + "." + encode(sign(content)), expiresAt);
        } catch (Exception exception) {
            throw new IllegalStateException("Não foi possível emitir o token de acesso.", exception);
        }
    }

    public UUID validateAccessToken(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            Map<String, Object> header = objectMapper.readValue(URL_DECODER.decode(parts[0]), new TypeReference<>() { });
            if (!"HS256".equals(header.get("alg")) || !"JWT".equals(header.get("typ"))) return null;
            String content = parts[0] + "." + parts[1];
            if (!MessageDigest.isEqual(sign(content), URL_DECODER.decode(parts[2]))) return null;
            Map<String, Object> claims = objectMapper.readValue(URL_DECODER.decode(parts[1]), new TypeReference<>() { });
            long expiration = ((Number) claims.get("exp")).longValue();
            if (!"pequenos-passos-api".equals(claims.get("iss")) || expiration <= Instant.now().getEpochSecond()) return null;
            return UUID.fromString((String) claims.get("sub"));
        } catch (Exception exception) {
            return null;
        }
    }

    public String newRefreshToken() {
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        return URL_ENCODER.encodeToString(randomBytes);
    }

    public String hashRefreshToken(String token) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 indisponível.", exception);
        }
    }

    public Instant refreshTokenExpiry() { return Instant.now().plusSeconds(REFRESH_TOKEN_SECONDS); }
    private String encode(byte[] value) { return URL_ENCODER.encodeToString(value); }

    private byte[] sign(String content) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(signingKey);
        return mac.doFinal(content.getBytes(StandardCharsets.US_ASCII));
    }

    public record IssuedAccessToken(String value, Instant expiresAt) { }
}
