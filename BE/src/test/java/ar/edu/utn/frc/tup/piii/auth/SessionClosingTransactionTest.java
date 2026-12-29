package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginRequest;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.TrustedIpRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.AuthTokenService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtBlacklistService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtTokenProvider;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class SessionClosingTransactionTest {

    private static final String EMAIL = "brock@example.invalid";

    private AnnotationConfigApplicationContext context;
    private AuthService authService;
    private JwtBlacklistService blacklist;
    private JwtTokenProvider jwt;
    private User user;

    @BeforeEach
    void setUp() {
        context = AuthTransactionContext.start();
        authService = context.getBean(AuthService.class);
        blacklist = context.getBean(JwtBlacklistService.class);
        jwt = context.getBean(JwtTokenProvider.class);
        user = context.getBean(UserRepository.class).save(User.builder()
                .username("brock").email(EMAIL).emailVerified(true).build());
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    void resettingThePasswordClosesEverySessionAndForgetsTrustedAddresses() {
        AuthResponse session = authService.issueTokensAndTrustIp(user, "10.0.0.9", "UA", "es");
        PasswordResetService resets = context.getBean(PasswordResetService.class);
        resets.initiateReset(EMAIL);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        Mockito.verify(context.getBean(EmailService.class))
                .sendPasswordResetCode(eq(EMAIL), anyString(), code.capture());

        resets.resetPassword(EMAIL, code.getValue(), "otra-clave-de-prueba");

        assertThatThrownBy(() -> authService.refresh(session.refreshToken()))
                .isInstanceOf(BadCredentialsException.class);
        Mockito.verify(blacklist).blacklist(jwt.extractJti(session.accessToken()), jwt.getExpiryMs());
        assertThat(context.getBean(TrustedIpRepository.class)
                .findActiveByUserIdAndIpAddress(user.getId(), "10.0.0.9", LocalDateTime.now())).isEmpty();
    }

    @Test
    void loggingOutRevokesTheAccessTokensOfThatSessionEvenWithoutTheHeader() {
        AuthResponse session = context.getBean(AuthTokenService.class).issueTokens(user, true);
        String first = jwt.extractJti(session.accessToken());
        String second = jwt.extractJti(authService.refresh(session.refreshToken()).accessToken());

        authService.logout(session.refreshToken(), null);

        Mockito.verify(blacklist).trackSuperseded(anyLong(), eq(first), eq(jwt.getExpiryMs()));
        Mockito.verify(blacklist).blacklist(second, jwt.getExpiryMs());
        Mockito.verify(blacklist).revokeSuperseded(anyLong(), eq(jwt.getExpiryMs()), eq("REVOKED"));
    }

    @Test
    void newLoginAlsoRevokesTheAccessTokenOfAJustExpiredSession() {
        User stored = context.getBean(UserRepository.class).findById(user.getId()).orElseThrow();
        stored.setPasswordHash(context.getBean(org.springframework.security.crypto.password.PasswordEncoder.class)
                .encode("clave-de-prueba"));
        context.getBean(UserRepository.class).save(stored);
        authService.trustClientIp(stored, "10.0.0.9");
        AuthResponse old = context.getBean(AuthTokenService.class).issueTokens(stored, false);
        var repository = context.getBean(ar.edu.utn.frc.tup.piii.auth.repository.RefreshTokenRepository.class);
        var row = repository.findAll().get(0);
        row.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        repository.save(row);

        authService.login(new LoginRequest("brock", "clave-de-prueba", true), "10.0.0.9", "UA", "es");

        Mockito.verify(blacklist).blacklist(jwt.extractJti(old.accessToken()), jwt.getExpiryMs(), "DISPLACED");
    }
}
