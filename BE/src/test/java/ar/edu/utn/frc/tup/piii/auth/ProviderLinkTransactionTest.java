package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.TrustedIpRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserOAuthAccountRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.CustomOAuth2User;
import ar.edu.utn.frc.tup.piii.auth.service.OAuth2UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.util.AopTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderLinkTransactionTest {

    private static final String EMAIL = "dawn@example.invalid";

    private AnnotationConfigApplicationContext context;
    private UserRepository users;

    @BeforeEach
    void setUp() {
        context = AuthTransactionContext.start();
        users = context.getBean(UserRepository.class);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private User localUser(boolean verified) {
        return users.save(User.builder().username("dawn").email(EMAIL)
                .passwordHash("previous-hash").emailVerified(verified).build());
    }

    /** Ingreso por el proveedor con la respuesta de su API simulada. */
    private User signIn(String provider, boolean emailVerified) {
        OAuth2UserService proxied = context.getBean(OAuth2UserService.class);
        OAuth2UserService spy = Mockito.spy((OAuth2UserService) AopTestUtils.getUltimateTargetObject(proxied));
        Map<String, Object> attributes = "google".equals(provider)
                ? Map.of("sub", "sub-1", "email", EMAIL, "email_verified", emailVerified)
                : Map.of("id", 1, "email", EMAIL);
        Mockito.doReturn(new DefaultOAuth2User(List.of(), attributes, "email"))
                .when(spy).fetchFromProvider(Mockito.any());
        var transaction = new org.springframework.transaction.support.TransactionTemplate(
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        return transaction.execute(status -> ((CustomOAuth2User) spy.loadUser(request(provider))).getUser());
    }

    private OAuth2UserRequest request(String provider) {
        ClientRegistration registration = ClientRegistration.withRegistrationId(provider)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .clientId("client-id")
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://example.invalid/authorize")
                .tokenUri("https://example.invalid/token")
                .build();
        return new OAuth2UserRequest(registration, new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "t", Instant.now(), Instant.now().plusSeconds(60)));
    }

    @Test
    void emailNotVerifiedByTheProviderIsNotLinked() {
        localUser(true);

        assertThatThrownBy(() -> signIn("google", false)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> signIn("github", false)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(context.getBean(UserOAuthAccountRepository.class).findAll()).isEmpty();
    }

    @Test
    void linkingAnUnverifiedLocalAccountDropsEverythingIssuedBefore() {
        User previous = localUser(false);
        AuthService authService = context.getBean(AuthService.class);
        AuthResponse session = authService.issueTokensAndTrustIp(previous, "10.0.0.7", "UA", "es");

        signIn("google", true);

        User linked = users.findById(previous.getId()).orElseThrow();
        assertThat(linked.getPasswordHash()).isNull();
        assertThat(linked.isEmailVerified()).isTrue();
        assertThat(context.getBean(TrustedIpRepository.class).findAll()).isEmpty();
        assertThatThrownBy(() -> authService.refresh(session.refreshToken()))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void linkingAVerifiedLocalAccountKeepsItsPassword() {
        User previous = localUser(true);

        signIn("google", true);

        assertThat(users.findById(previous.getId()).orElseThrow().getPasswordHash()).isEqualTo("previous-hash");
    }
}
