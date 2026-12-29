package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.RefreshToken;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.RefreshTokenRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.TrustedIpRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.TwoFactorChallengeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Deja una cuenta sin nada de lo emitido antes: sesiones, desafios pendientes e IP de confianza. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSessionService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final TrustedIpRepository trustedIpRepository;
    private final TwoFactorChallengeRepository twoFactorChallengeRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtBlacklistService jwtBlacklistService;

    @Transactional
    public void closeAll(User user) {
        LocalDateTime now = LocalDateTime.now();
        long accessMs = jwtTokenProvider.getExpiryMs();
        // Incluye las renovaciones recien vencidas, cuyo token de acceso puede seguir vivo.
        List<RefreshToken> sessions = refreshTokenRepository.findActiveByUserId(
                user.getId(), now.minus(Duration.ofMillis(accessMs)));
        for (RefreshToken session : sessions) {
            session.setRevokedAt(now);
            refreshTokenRepository.save(session);
            if (session.getAccessJti() != null) {
                jwtBlacklistService.blacklist(session.getAccessJti(), accessMs);
            }
            jwtBlacklistService.revokeSuperseded(session.getId(), accessMs, "REVOKED");
        }
        twoFactorChallengeRepository.deleteByUserId(user.getId());
        trustedIpRepository.deleteByUserId(user.getId());
        log.info("Closed all sessions for user id={}", user.getId());
    }
}
