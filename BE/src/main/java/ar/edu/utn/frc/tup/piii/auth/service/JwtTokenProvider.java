package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class JwtTokenProvider {

    /** HS256 necesita al menos 256 bits. */
    private static final int MIN_SECRET_BYTES = 32;

    /** Valores de ejemplo que están o estuvieron en el repositorio: son públicos. */
    private static final Set<String> EXAMPLE_SECRETS = Set.of(
            "dev_secret_cambiar_en_prod_min32chars",
            "change_me_random_secret_min_32_chars",
            "todo_cambiar_por_secreto_aleatorio_min32chars");

    private final SecretKey secretKey;
    private final long expiryMs;

    public JwtTokenProvider(
            @Value("${codemon.jwt.secret}") String secret,
            @Value("${codemon.jwt.expiry-ms}") long expiryMs) {
        requireOwnSecret(secret);
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiryMs = expiryMs;
    }

    private static void requireOwnSecret(String secret) {
        String problem = null;
        if (secret == null || secret.isBlank()) {
            problem = "no está definida";
        } else if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            problem = "tiene menos de " + MIN_SECRET_BYTES + " caracteres";
        } else if (EXAMPLE_SECRETS.contains(secret.trim().toLowerCase(Locale.ROOT))) {
            problem = "es un valor de ejemplo del repositorio";
        }
        if (problem != null) {
            throw new IllegalStateException("JWT_SECRET " + problem + ". El servidor no arranca sin una clave "
                    + "propia para firmar las sesiones: generá una con `openssl rand -hex 32` y definila "
                    + "en la variable JWT_SECRET (o en el .env).");
        }
    }

    public String generateAccessToken(User user) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expiryMs);
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiration(expiry)
                .signWith(secretKey)
                .compact();
    }

    public String generateRefreshToken() {
        return UUID.randomUUID().toString();
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    public Long extractUserId(String token) {
        return Long.parseLong(parseClaims(token).getSubject());
    }

    public String extractJti(String token) {
        return parseClaims(token).getId();
    }

    public Date extractExpiration(String token) {
        return parseClaims(token).getExpiration();
    }

    public long getExpiryMs() {
        return expiryMs;
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
