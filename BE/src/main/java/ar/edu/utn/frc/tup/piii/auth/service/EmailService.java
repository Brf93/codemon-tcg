package ar.edu.utn.frc.tup.piii.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String fromAddress;

    @Async
    public void send2FACode(String toEmail, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Your Codemon login code");
            message.setText(
                    "Codemon TCG — Two-Factor Authentication\n\n" +
                    "Your login code is: " + code + "\n\n" +
                    "This code expires in 5 minutes and can only be used once.\n" +
                    "If you did not attempt to log in, please change your password immediately."
            );
            mailSender.send(message);
            log.info("2FA email sent to {}", mask(toEmail));
        } catch (MailException e) {
            log.error("Failed to send 2FA email to {}: {}", mask(toEmail), mask(e.getMessage(), toEmail));
        }
    }

    @Async
    public void sendPasswordResetCode(String toEmail, String username, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Codemon — Password Reset Code");
            message.setText(
                    "Hi " + username + ",\n\n" +
                    "Your password reset code is: " + code + "\n\n" +
                    "This code expires in 30 minutes.\n" +
                    "If you did not request this, please ignore this email."
            );
            mailSender.send(message);
            log.info("Password reset email sent to {}", mask(toEmail));
        } catch (MailException e) {
            log.error("Failed to send password reset email to {}: {}", mask(toEmail), mask(e.getMessage(), toEmail));
        }
    }

    @Async
    public void sendVerificationCode(String toEmail, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Your Codemon verification code");
            message.setText(
                    "Welcome to Codemon TCG!\n\n" +
                    "Your verification code is: " + code + "\n\n" +
                    "This code expires in 30 minutes.\n" +
                    "If you did not create an account, please ignore this email."
            );
            mailSender.send(message);
            log.info("Verification email sent to {}", mask(toEmail));
        } catch (MailException e) {
            log.error("Failed to send verification email to {}: {}", mask(toEmail), mask(e.getMessage(), toEmail));
        }
    }

    /** Deja la primera letra y el dominio: alcanza para diagnosticar sin registrar el correo. */
    private static String mask(String email) {
        int at = email.indexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }

    /** El error del servidor de correo puede repetir la dirección. */
    private static String mask(String errorMessage, String email) {
        return errorMessage == null ? null : errorMessage.replace(email, mask(email));
    }
}
