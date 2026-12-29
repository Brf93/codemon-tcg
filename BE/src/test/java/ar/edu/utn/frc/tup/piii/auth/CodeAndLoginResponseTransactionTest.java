package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.dto.LoginRequest;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.EmailVerificationRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.PasswordResetRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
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
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class CodeAndLoginResponseTransactionTest {

    private static final String EMAIL = "misty@example.invalid";

    private AnnotationConfigApplicationContext context;
    private EmailService emailService;
    private User user;

    @BeforeEach
    void setUp() {
        context = AuthTransactionContext.start();
        emailService = context.getBean(EmailService.class);
        user = context.getBean(UserRepository.class).save(User.builder()
                .username("misty").email(EMAIL).emailVerified(false).build());
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private String wrong(String code) {
        return String.format("%06d", (Integer.parseInt(code) + 1) % 1_000_000);
    }

    private String lastVerificationCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        Mockito.verify(emailService, Mockito.atLeastOnce()).sendVerificationCode(eq(EMAIL), code.capture());
        return code.getValue();
    }

    private String lastResetCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        Mockito.verify(emailService, Mockito.atLeastOnce())
                .sendPasswordResetCode(eq(EMAIL), anyString(), code.capture());
        return code.getValue();
    }

    @Test
    void newVerificationCodeKeepsTheBlock() {
        EmailVerificationService service = context.getBean(EmailVerificationService.class);
        service.initiateVerification(user);
        for (int i = 0; i < 5; i++) {
            catchThrowable(() -> service.verifyCode(EMAIL, wrong(lastVerificationCode())));
        }

        service.resendCode(EMAIL);

        assertThatThrownBy(() -> service.verifyCode(EMAIL, lastVerificationCode()))
                .isInstanceOf(TooManyVerificationAttemptsException.class);
    }

    @Test
    void newResetCodeKeepsTheBlockAndTheAttempts() {
        PasswordResetService service = context.getBean(PasswordResetService.class);
        PasswordResetRepository resets = context.getBean(PasswordResetRepository.class);
        service.initiateReset(EMAIL);
        for (int i = 0; i < 4; i++) {
            catchThrowable(() -> service.verifyCode(EMAIL, wrong(lastResetCode())));
        }
        var reset = resets.findByUserId(user.getId()).orElseThrow();
        reset.setLastResendAt(LocalDateTime.now().minusMinutes(2));
        resets.save(reset);

        service.initiateReset(EMAIL);

        assertThatThrownBy(() -> service.verifyCode(EMAIL, wrong(lastResetCode())))
                .isInstanceOf(TooManyVerificationAttemptsException.class);
    }

    @Test
    void repeatedRequestsAnswerLikeAnUnknownEmail() {
        PasswordResetService resets = context.getBean(PasswordResetService.class);
        EmailVerificationService verifications = context.getBean(EmailVerificationService.class);
        verifications.initiateVerification(user);
        resets.initiateReset(EMAIL);
        verifications.resendCode(EMAIL);

        assertThat(catchThrowable(() -> resets.initiateReset(EMAIL))).isNull();
        assertThat(catchThrowable(() -> verifications.resendCode(EMAIL))).isNull();
        assertThat(context.getBean(EmailVerificationRepository.class).findByUserId(user.getId())).isPresent();
        Mockito.verify(emailService).sendPasswordResetCode(eq(EMAIL), anyString(), anyString());
    }

    @Test
    void unknownUserAndWrongPasswordAnswerTheSame() {
        AuthService authService = context.getBean(AuthService.class);

        for (String name : new String[]{"nadie", "nadie@example.invalid", "misty", EMAIL}) {
            assertThatThrownBy(() -> authService.login(
                    new LoginRequest(name, "cualquier-cosa", true), "10.0.0.1", "UA", "es"))
                    .isExactlyInstanceOf(BadCredentialsException.class)
                    .hasMessage("Invalid credentials");
        }
    }
}
