package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.dto.LoginRequest;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailService;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;

class TwoFactorLimitTransactionTest {

    private static final String PASSWORD = "clave-de-prueba";
    private static final String IP = "10.0.0.1";

    private AnnotationConfigApplicationContext context;
    private AuthService authService;
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        context = AuthTransactionContext.start();
        authService = context.getBean(AuthService.class);
        emailService = context.getBean(EmailService.class);
        context.getBean(UserRepository.class).save(User.builder()
                .username("ash").email("ash@example.invalid")
                .passwordHash(context.getBean(PasswordEncoder.class).encode(PASSWORD))
                .emailVerified(true).twoFactorEnabled(true).build());
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private String login() {
        return authService.login(new LoginRequest("ash", PASSWORD, true), IP, "UA", "es").verificationToken();
    }

    @Test
    void sessionLengthFollowsTheRememberMeChoice() {
        var tokens = context.getBean(ar.edu.utn.frc.tup.piii.auth.repository.RefreshTokenRepository.class);
        for (boolean rememberMe : new boolean[]{false, true}) {
            String token = authService.login(new LoginRequest("ash", PASSWORD, rememberMe), IP, "UA", "es")
                    .verificationToken();
            String refresh = authService.verify2FA(token, lastCode(), IP, "UA", "es").refreshToken();

            var stored = tokens.findByTokenHash(context
                    .getBean(ar.edu.utn.frc.tup.piii.auth.service.AuthTokenService.class).hashToken(refresh))
                    .orElseThrow();
            assertThat(stored.getExpiresAt().isAfter(java.time.LocalDateTime.now().plusDays(1)))
                    .isEqualTo(rememberMe);
        }
    }

    private String lastCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        Mockito.verify(emailService, Mockito.atLeastOnce()).send2FACode(eq("ash@example.invalid"), code.capture());
        return code.getValue();
    }

    private String wrongCode() {
        return String.format("%06d", (Integer.parseInt(lastCode()) + 1) % 1_000_000);
    }

    private void fail(String token, int times) {
        for (int i = 0; i < times; i++) {
            assertThatThrownBy(() -> authService.verify2FA(token, wrongCode(), IP, "UA", "es"))
                    .isInstanceOf(BadCredentialsException.class);
        }
    }

    @Test
    void fifthWrongCodeBlocksEvenTheRightOne() {
        String token = login();
        fail(token, 4);

        assertThatThrownBy(() -> authService.verify2FA(token, wrongCode(), IP, "UA", "es"))
                .isInstanceOf(TooManyVerificationAttemptsException.class);
        assertThatThrownBy(() -> authService.verify2FA(token, lastCode(), IP, "UA", "es"))
                .isInstanceOf(TooManyVerificationAttemptsException.class);
    }

    @Test
    void loggingInAgainKeepsTheAttemptCount() {
        fail(login(), 4);
        String token = login();

        assertThatThrownBy(() -> authService.verify2FA(token, wrongCode(), IP, "UA", "es"))
                .isInstanceOf(TooManyVerificationAttemptsException.class);
        assertThatThrownBy(this::login).isInstanceOf(TooManyVerificationAttemptsException.class);
    }

    @Test
    void challengeOnlyWorksFromTheAddressThatSentThePassword() {
        String token = login();

        assertThatThrownBy(() -> authService.verify2FA(token, lastCode(), "10.0.0.2", "UA", "es"))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(authService.verify2FA(token, lastCode(), IP, "UA", "es").accessToken()).isNotBlank();
    }

    @Test
    void sameCodeSentTwiceAtOnceIsAcceptedOnce() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                String token = login();
                String code = lastCode();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Boolean>> results = List.of(
                        pool.submit(() -> accepted(start, token, code)),
                        pool.submit(() -> accepted(start, token, code)));
                start.countDown();

                int accepted = 0;
                for (Future<Boolean> result : results) {
                    accepted += result.get() ? 1 : 0;
                }
                assertThat(accepted).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean accepted(CountDownLatch start, String token, String code) throws InterruptedException {
        start.await();
        try {
            authService.verify2FA(token, code, IP, "UA", "es");
            return true;
        } catch (BadCredentialsException e) {
            return false;
        }
    }
}
