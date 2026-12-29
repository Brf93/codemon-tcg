package ar.edu.utn.frc.tup.piii.auth.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class EmailServiceLogTest {

    private static final String EMAIL = "ash.ketchum@pokemon.com";

    @Mock private JavaMailSender mailSender;
    @InjectMocks private EmailService emailService;

    @Test
    void sentMails_logTheAddressMasked(CapturedOutput output) {
        emailService.send2FACode(EMAIL, "123456");
        emailService.sendPasswordResetCode(EMAIL, "ash", "123456");
        emailService.sendVerificationCode(EMAIL, "123456");

        assertThat(output.getAll()).contains("a***@pokemon.com").doesNotContain(EMAIL);
    }

    @Test
    void failedMails_logTheAddressMasked_evenWhenTheErrorQuotesIt(CapturedOutput output) {
        doThrow(new MailSendException("Invalid address: " + EMAIL))
                .when(mailSender).send(any(SimpleMailMessage.class));

        emailService.send2FACode(EMAIL, "123456");
        emailService.sendPasswordResetCode(EMAIL, "ash", "123456");
        emailService.sendVerificationCode(EMAIL, "123456");

        assertThat(output.getAll()).contains("a***@pokemon.com").doesNotContain(EMAIL);
    }
}
