package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.TwoFactorChallenge;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.TwoFactorChallengeRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.shared.exception.EmailCodeExpiredException;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    private static final int CODE_EXPIRY_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 5;
    private static final int BLOCK_MINUTES = 15;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TwoFactorChallengeRepository challengeRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final UserRepository userRepository;

    /** Cuenta que paso el segundo factor y lo que habia elegido al ingresar. */
    public record VerifiedChallenge(User user, boolean rememberMe) {
    }

    @Transactional
    public String initiateChallenge(User user, String clientIp, boolean rememberMe) {
        // El bloqueo de la fila del usuario ordena los pedidos simultaneos de una misma cuenta.
        userRepository.findByIdForUpdate(user.getId());
        int previousAttempts = carriedAttempts(challengeRepository.findByUserId(user.getId()));
        challengeRepository.deleteByUserId(user.getId());

        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        String rawToken = UUID.randomUUID().toString();

        TwoFactorChallenge challenge = TwoFactorChallenge.builder()
                .user(user)
                .tokenHash(hashToken(rawToken))
                .codeHash(passwordEncoder.encode(rawCode))
                .expiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES))
                .attemptsCount(previousAttempts)
                .clientIp(clientIp)
                .rememberMe(rememberMe)
                .build();
        challengeRepository.save(challenge);

        emailService.send2FACode(user.getEmail(), rawCode);
        log.info("2FA challenge initiated for user id={}", user.getId());
        return rawToken;
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public VerifiedChallenge verifyChallenge(String rawToken, String rawCode, String clientIp) {
        String tokenHash = hashToken(rawToken);
        Long userId = challengeRepository.findUserIdByTokenHash(tokenHash)
                .orElseThrow(TwoFactorService::invalidToken);
        // Se lee el desafio recien despues del bloqueo: asi cada codigo sirve una sola vez.
        userRepository.findByIdForUpdate(userId);
        TwoFactorChallenge challenge = challengeRepository.findByTokenHash(tokenHash)
                .filter(c -> Objects.equals(c.getClientIp(), clientIp))
                .orElseThrow(TwoFactorService::invalidToken);

        if (challenge.isBlocked()) {
            throw new TooManyVerificationAttemptsException(
                    "2FA is temporarily blocked. Please try again later.");
        }
        if (challenge.isExpired()) {
            throw new EmailCodeExpiredException("2FA_CODE_EXPIRED");
        }
        if (!passwordEncoder.matches(rawCode, challenge.getCodeHash())) {
            challenge.setAttemptsCount(challenge.getAttemptsCount() + 1);
            if (challenge.getAttemptsCount() >= MAX_ATTEMPTS) {
                challenge.setBlockedUntil(LocalDateTime.now().plusMinutes(BLOCK_MINUTES));
                challengeRepository.save(challenge);
                throw new TooManyVerificationAttemptsException("TOO_MANY_2FA_ATTEMPTS");
            }
            challengeRepository.save(challenge);
            throw new BadCredentialsException("Invalid 2FA code");
        }

        User user = challenge.getUser();
        challengeRepository.deleteByUserId(user.getId());
        log.info("2FA verified for user id={}", user.getId());
        return new VerifiedChallenge(user, challenge.isRememberMe());
    }

    /** Los intentos fallidos se conservan entre ingresos hasta acertar o cumplir un bloqueo. */
    private int carriedAttempts(List<TwoFactorChallenge> previous) {
        if (previous.stream().anyMatch(TwoFactorChallenge::isBlocked)) {
            throw new TooManyVerificationAttemptsException(
                    "2FA is temporarily blocked. Please try again later.");
        }
        return previous.stream()
                .filter(c -> c.getBlockedUntil() == null)
                .mapToInt(TwoFactorChallenge::getAttemptsCount)
                .max()
                .orElse(0);
    }

    private static BadCredentialsException invalidToken() {
        return new BadCredentialsException("Invalid or expired 2FA token");
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
