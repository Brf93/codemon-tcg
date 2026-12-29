package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.DefaultAvatars;
import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.RegisterRequest;
import ar.edu.utn.frc.tup.piii.auth.entity.RefreshToken;
import ar.edu.utn.frc.tup.piii.auth.entity.TrustedIp;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.RefreshTokenRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.TrustedIpRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import static ar.edu.utn.frc.tup.piii.auth.service.LoginEventService.METHOD_PASSWORD;
import ar.edu.utn.frc.tup.piii.decks.service.DeckService;
import ar.edu.utn.frc.tup.piii.shared.exception.EmailNotVerifiedException;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.shared.exception.SessionDisplacedException;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int TRUSTED_IP_DAYS = 7;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TrustedIpRepository trustedIpRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthTokenService authTokenService;
    private final PasswordEncoder passwordEncoder;
    private final DeckService deckService;
    private final EmailVerificationService emailVerificationService;
    private final TwoFactorService twoFactorService;
    private final JwtBlacklistService jwtBlacklistService;
    private final LoginEventService loginEventService;
    private final CodemonMetrics metrics;

    // Solo true en el perfil `e2e`: relaja el step-up 2FA por IP nueva para tests automatizados.
    // Default false (seguro). Los usuarios con 2FA explicito siguen protegidos igual.
    @Value("${codemon.auth.skip-untrusted-ip-2fa:false}")
    private boolean skipUntrustedIp2fa;

    private volatile String placeholderHash;

    @Transactional
    public AuthResponse register(RegisterRequest request, String registrationIp, String userAgent, String acceptLanguage) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadCredentialsException("Passwords do not match");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException("Email already registered");
        }
        if (userRepository.existsByUsername(request.username())) {
            throw new IllegalArgumentException("Username already taken");
        }

        User user = User.builder()
                .username(request.username())
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .emailVerified(false)
                .registrationIp(registrationIp)
                .avatarUrl(DefaultAvatars.random())
                .build();
        userRepository.save(user);
        log.info("Registered new user: {}", user.getUsername());
        emailVerificationService.initiateVerification(user);
        deckService.assignStarterDecksToUser(user.getId());
        saveTrustedIp(user, registrationIp);
        loginEventService.record(user, registrationIp, METHOD_PASSWORD, userAgent, acceptLanguage);
        metrics.recordUserRegistered();

        return authTokenService.issueTokens(user, true);
    }

    @Transactional
    public LoginResponse login(LoginRequest request, String clientIp, String userAgent, String acceptLanguage) {
        // Cuenta inexistente, sin contrasena o contrasena equivocada: misma respuesta y mismo trabajo.
        User user = resolveUser(request.usernameOrEmail()).orElse(null);
        String storedHash = user != null ? user.getPasswordHash() : null;
        boolean matches = passwordEncoder.matches(request.password(),
                storedHash != null ? storedHash : placeholderHash());
        if (storedHash == null || !matches) {
            throw new BadCredentialsException("Invalid credentials");
        }
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Email not verified");
        }

        boolean ipTrusted = trustedIpRepository
                .findActiveByUserIdAndIpAddress(user.getId(), clientIp, LocalDateTime.now())
                .isPresent();

        if (user.isTwoFactorEnabled() || (!ipTrusted && !skipUntrustedIp2fa)) {
            String verificationToken = twoFactorService.initiateChallenge(user, clientIp, request.rememberMe());
            log.info("2FA challenge issued for user: {} (ip trusted: {})", user.getUsername(), ipTrusted);
            return LoginResponse.challenge(verificationToken);
        }

        saveTrustedIp(user, clientIp);
        loginEventService.record(user, clientIp, METHOD_PASSWORD, userAgent, acceptLanguage);
        displaceExistingSessions(user);
        log.info("User logged in from trusted IP: {}", user.getUsername());
        return LoginResponse.tokens(authTokenService.issueTokens(user, request.rememberMe()));
    }

    @Transactional
    public AuthResponse refresh(String rawRefreshToken) {
        String tokenHash = authTokenService.hashToken(rawRefreshToken);
        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Refresh token not found"));

        if (stored.isRevoked()) {
            if (RefreshToken.REASON_DISPLACED.equals(stored.getRevocationReason())) {
                throw new SessionDisplacedException();
            }
            throw new BadCredentialsException("Refresh token has been revoked");
        }
        if (stored.isExpired()) {
            throw new BadCredentialsException("Refresh token has expired");
        }

        String newAccessToken = jwtTokenProvider.generateAccessToken(stored.getUser());
        if (stored.getAccessJti() != null) {
            jwtBlacklistService.trackSuperseded(stored.getId(), stored.getAccessJti(), jwtTokenProvider.getExpiryMs());
        }
        stored.setAccessJti(jwtTokenProvider.extractJti(newAccessToken));
        refreshTokenRepository.save(stored);
        return new AuthResponse(newAccessToken, rawRefreshToken,
                jwtTokenProvider.getExpiryMs() / 1000);
    }

    @Transactional
    public void logout(String rawRefreshToken, String rawAccessToken) {
        String tokenHash = authTokenService.hashToken(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setRevokedAt(LocalDateTime.now());
            refreshTokenRepository.save(token);
            if (token.getAccessJti() != null) {
                jwtBlacklistService.blacklist(token.getAccessJti(), jwtTokenProvider.getExpiryMs());
            }
            jwtBlacklistService.revokeSuperseded(token.getId(), jwtTokenProvider.getExpiryMs(), "REVOKED");
            log.info("Revoked refresh token for user id: {}", token.getUser().getId());
        });

        if (rawAccessToken != null && jwtTokenProvider.validateToken(rawAccessToken)) {
            String jti = jwtTokenProvider.extractJti(rawAccessToken);
            long remainingMs = jwtTokenProvider.extractExpiration(rawAccessToken).getTime() - System.currentTimeMillis();
            jwtBlacklistService.blacklist(jti, remainingMs);
        }
    }

    private Optional<User> resolveUser(String usernameOrEmail) {
        return usernameOrEmail.contains("@")
                ? userRepository.findByEmail(usernameOrEmail)
                : userRepository.findByUsername(usernameOrEmail);
    }

    private String placeholderHash() {
        if (placeholderHash == null) {
            placeholderHash = passwordEncoder.encode(UUID.randomUUID().toString());
        }
        return placeholderHash;
    }

    // El mismo noRollbackFor que TwoFactorService: el intento fallido tiene que quedar contado.
    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public AuthResponse verify2FA(String rawToken, String rawCode, String clientIp, String userAgent, String acceptLanguage) {
        TwoFactorService.VerifiedChallenge verified = twoFactorService.verifyChallenge(rawToken, rawCode, clientIp);
        User user = verified.user();
        saveTrustedIp(user, clientIp);
        loginEventService.record(user, clientIp, METHOD_PASSWORD, userAgent, acceptLanguage);
        displaceExistingSessions(user);
        return authTokenService.issueTokens(user, verified.rememberMe());
    }

    @Transactional
    public AuthResponse issueTokensAndTrustIp(User user, String clientIp, String userAgent, String acceptLanguage) {
        saveTrustedIp(user, clientIp);
        loginEventService.record(user, clientIp, METHOD_PASSWORD, userAgent, acceptLanguage);
        return authTokenService.issueTokens(user, true);
    }

    /** Ingreso con Google o GitHub: si la cuenta tiene el segundo factor activado, todavia falta el codigo. */
    @Transactional
    public LoginResponse loginWithProvider(User user, String clientIp, String userAgent, String acceptLanguage) {
        if (user.isTwoFactorEnabled()) {
            return LoginResponse.challenge(twoFactorService.initiateChallenge(user, clientIp, true));
        }
        return LoginResponse.tokens(issueTokensAndTrustIp(user, clientIp, userAgent, acceptLanguage));
    }

    @Transactional
    public void trustClientIp(User user, String clientIp) {
        saveTrustedIp(user, clientIp);
    }

    @Transactional
    public AuthResponse issueTokens(User user) {
        return authTokenService.issueTokens(user, true);
    }

    private void displaceExistingSessions(User user) {
        // Incluye las renovaciones recien vencidas, cuyo token de acceso puede seguir vivo.
        List<RefreshToken> active = refreshTokenRepository.findActiveByUserId(user.getId(),
                LocalDateTime.now().minus(Duration.ofMillis(jwtTokenProvider.getExpiryMs())));
        if (active.isEmpty()) return;
        LocalDateTime now = LocalDateTime.now();
        for (RefreshToken token : active) {
            token.setRevokedAt(now);
            token.setRevocationReason(RefreshToken.REASON_DISPLACED);
            refreshTokenRepository.save(token);
            if (token.getAccessJti() != null) {
                jwtBlacklistService.blacklist(token.getAccessJti(), jwtTokenProvider.getExpiryMs(), "DISPLACED");
            }
            jwtBlacklistService.revokeSuperseded(token.getId(), jwtTokenProvider.getExpiryMs(), "DISPLACED");
        }
        log.info("Displaced {} active session(s) for user id={}", active.size(), user.getId());
    }

    private void saveTrustedIp(User user, String clientIp) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiry = now.plusDays(TRUSTED_IP_DAYS);
        trustedIpRepository.findActiveByUserIdAndIpAddress(user.getId(), clientIp, now)
                .or(() -> trustedIpRepository.findByUserIdAndIpAddress(user.getId(), clientIp))
                .ifPresentOrElse(
                        tip -> {
                            tip.setLastUsedAt(now);
                            tip.setExpiresAt(expiry);
                            trustedIpRepository.save(tip);
                        },
                        () -> trustedIpRepository.save(TrustedIp.builder()
                                .user(user)
                                .ipAddress(clientIp)
                                .expiresAt(expiry)
                                .build())
                );
        log.info("Trusted IP saved for user id={}: {}", user.getId(), clientIp);
    }
}
