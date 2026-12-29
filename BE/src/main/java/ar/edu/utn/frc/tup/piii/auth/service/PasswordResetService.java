package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.PasswordReset;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.PasswordResetRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.shared.exception.EmailCodeExpiredException;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private static final int CODE_EXPIRY_MINUTES = 30;
    private static final int MAX_ATTEMPTS = 5;
    private static final int BLOCK_MINUTES = 15;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PasswordResetRepository passwordResetRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AccountSessionService accountSessionService;

    @Transactional
    public void initiateReset(String email) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            return;
        }

        PasswordReset existing = passwordResetRepository.findByUserId(user.getId()).orElse(null);
        if (existing != null && existing.getLastResendAt() != null &&
                existing.getLastResendAt().plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(LocalDateTime.now())) {
            // Misma respuesta que para un correo sin cuenta.
            return;
        }

        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));

        // Se reutiliza el registro: un codigo nuevo no levanta un bloqueo ni reinicia los intentos.
        PasswordReset reset = existing != null ? existing : PasswordReset.builder().user(user).build();
        if (reset.getBlockedUntil() != null && !reset.isBlocked()) {
            reset.setAttemptsCount(0);
            reset.setBlockedUntil(null);
        }
        reset.setCodeHash(passwordEncoder.encode(rawCode));
        reset.setCodeExpiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES));
        reset.setLastResendAt(LocalDateTime.now());
        passwordResetRepository.save(reset);

        emailService.sendPasswordResetCode(user.getEmail(), user.getUsername(), rawCode);
        log.info("Password reset initiated for user id={}", user.getId());
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public void verifyCode(String email, String rawCode) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid reset request"));
        userRepository.findByIdForUpdate(user.getId());

        PasswordReset reset = passwordResetRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BadCredentialsException("Invalid reset request"));

        if (reset.isBlocked()) {
            throw new TooManyVerificationAttemptsException(
                    "Account is temporarily blocked. Please try again later.");
        }

        if (reset.isExpired()) {
            throw new EmailCodeExpiredException("CODE_EXPIRED");
        }

        if (!passwordEncoder.matches(rawCode, reset.getCodeHash())) {
            reset.setAttemptsCount(reset.getAttemptsCount() + 1);
            if (reset.getAttemptsCount() >= MAX_ATTEMPTS) {
                reset.setBlockedUntil(LocalDateTime.now().plusMinutes(BLOCK_MINUTES));
                passwordResetRepository.save(reset);
                throw new TooManyVerificationAttemptsException("TOO_MANY_ATTEMPTS");
            }
            passwordResetRepository.save(reset);
            throw new BadCredentialsException("Invalid reset request");
        }

        log.info("Reset code verified for user id={}", user.getId());
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public User resetPassword(String email, String rawCode, String newPassword) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid reset request"));
        userRepository.findByIdForUpdate(user.getId());

        PasswordReset reset = passwordResetRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BadCredentialsException("Invalid reset request"));

        if (reset.isBlocked()) {
            throw new TooManyVerificationAttemptsException(
                    "Account is temporarily blocked. Please try again later.");
        }

        if (reset.isExpired()) {
            throw new EmailCodeExpiredException("CODE_EXPIRED");
        }

        if (!passwordEncoder.matches(rawCode, reset.getCodeHash())) {
            reset.setAttemptsCount(reset.getAttemptsCount() + 1);
            if (reset.getAttemptsCount() >= MAX_ATTEMPTS) {
                reset.setBlockedUntil(LocalDateTime.now().plusMinutes(BLOCK_MINUTES));
                passwordResetRepository.save(reset);
                throw new TooManyVerificationAttemptsException("TOO_MANY_ATTEMPTS");
            }
            passwordResetRepository.save(reset);
            throw new BadCredentialsException("Invalid reset request");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        accountSessionService.closeAll(user);

        passwordResetRepository.deleteByUserId(user.getId());
        log.info("Password reset completed for user id={}", user.getId());
        return user;
    }
}
