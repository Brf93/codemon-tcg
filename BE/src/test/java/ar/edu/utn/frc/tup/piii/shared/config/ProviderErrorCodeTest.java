package ar.edu.utn.frc.tup.piii.shared.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderErrorCodeTest {

    @ParameterizedTest
    @ValueSource(strings = {"email_not_verified", "email_not_found", "github_email_private"})
    void knownCodeReachesTheLoginScreen(String code) {
        assertThat(SecurityConfig.providerErrorCode(
                new OAuth2AuthenticationException(new OAuth2Error(code), "detalle"))).isEqualTo(code);
    }

    @Test
    void anythingElseIsReportedWithoutDetail() {
        assertThat(SecurityConfig.providerErrorCode(
                new OAuth2AuthenticationException(new OAuth2Error("server_error"), "detalle interno")))
                .isEqualTo("login_failed");
        assertThat(SecurityConfig.providerErrorCode(
                new InternalAuthenticationServiceException("detalle interno"))).isEqualTo("login_failed");
    }
}
