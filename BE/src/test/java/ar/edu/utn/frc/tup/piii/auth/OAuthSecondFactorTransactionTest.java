package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.handler.OAuth2SuccessHandler;
import ar.edu.utn.frc.tup.piii.auth.repository.TrustedIpRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.TwoFactorChallengeRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.CustomOAuth2User;
import ar.edu.utn.frc.tup.piii.auth.service.LoginEventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OAuthSecondFactorTransactionTest {

    private AnnotationConfigApplicationContext context;
    private OAuth2SuccessHandler handler;
    private User user;

    @BeforeEach
    void setUp() {
        context = AuthTransactionContext.start();
        handler = new OAuth2SuccessHandler(context.getBean(AuthService.class),
                context.getBean(LoginEventService.class));
        ReflectionTestUtils.setField(handler, "frontendUrl", "http://front.invalid");
        user = context.getBean(UserRepository.class).save(User.builder()
                .username("gary").email("gary@example.invalid")
                .emailVerified(true).twoFactorEnabled(true).build());
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private String redirect() throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken(
                new CustomOAuth2User(user, Map.of(), "google"), null));
        return response.getRedirectedUrl();
    }

    @Test
    void accountWithSecondFactorGetsAChallengeInsteadOfASession() throws IOException {
        String url = redirect();

        assertThat(url).startsWith("http://front.invalid/auth/callback#2fa=").doesNotContain("token=");
        assertThat(context.getBean(TrustedIpRepository.class).findAll()).isEmpty();
        assertThat(context.getBean(TwoFactorChallengeRepository.class).findAll()).hasSize(1);
    }

    @Test
    void tokensTravelInTheFragmentAndTheHttpSessionEnds() throws IOException {
        user.setTwoFactorEnabled(false);
        context.getBean(UserRepository.class).save(user);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        var session = (org.springframework.mock.web.MockHttpSession) request.getSession();
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken(
                new CustomOAuth2User(user, Map.of(), "google"), null));

        java.net.URI url = java.net.URI.create(response.getRedirectedUrl());
        assertThat(url.getQuery()).isNull();
        assertThat(url.getFragment()).startsWith("token=").contains("&refreshToken=");
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void blockedSecondFactorReturnsToLoginWithACode() throws IOException {
        redirect();
        TwoFactorChallengeRepository challenges = context.getBean(TwoFactorChallengeRepository.class);
        var challenge = challenges.findAll().get(0);
        challenge.setBlockedUntil(java.time.LocalDateTime.now().plusMinutes(10));
        challenges.save(challenge);

        assertThat(redirect()).isEqualTo("http://front.invalid/auth/login?error=2fa_blocked");
    }
}
