package ar.edu.utn.frc.tup.piii.auth.handler;

import ar.edu.utn.frc.tup.piii.auth.dto.LoginResponse;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.CustomOAuth2User;
import ar.edu.utn.frc.tup.piii.auth.service.LoginEventService;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import ar.edu.utn.frc.tup.piii.shared.net.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final AuthService authService;
    private final LoginEventService loginEventService;

    @Value("${codemon.frontend-url}")
    private String frontendUrl;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        CustomOAuth2User principal = (CustomOAuth2User) authentication.getPrincipal();
        String clientIp      = ClientIp.from(request);
        String userAgent     = extractUserAgent(request);
        String acceptLanguage = extractAcceptLanguage(request);
        String provider      = principal.getProvider();

        // El ingreso termina en los tokens propios: la sesion HTTP del intercambio no sigue viva.
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();

        LoginResponse login;
        try {
            login = authService.loginWithProvider(principal.getUser(), clientIp, userAgent, acceptLanguage);
        } catch (TooManyVerificationAttemptsException e) {
            response.sendRedirect(frontendUrl + "/auth/login?error=2fa_blocked");
            return;
        }

        UriComponentsBuilder redirect = UriComponentsBuilder.fromUriString(frontendUrl + "/auth/callback");
        if (login.requires2FA()) {
            redirect.fragment("2fa=" + login.verificationToken());
        } else {
            loginEventService.record(principal.getUser(), clientIp, provider, userAgent, acceptLanguage);
            // En el fragmento: el navegador no lo manda a ningun servidor.
            redirect.fragment("token=" + login.accessToken() + "&refreshToken=" + login.refreshToken());
        }

        log.info("OAuth2 login for user id={} provider={} (second factor pending: {}), redirecting to callback",
                principal.getUser().getId(), provider, login.requires2FA());
        response.sendRedirect(redirect.build().toUriString());
    }

    private String extractUserAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua != null && ua.length() > 500) {
            return ua.substring(0, 500);
        }
        return ua;
    }

    private String extractAcceptLanguage(HttpServletRequest request) {
        String lang = request.getHeader("Accept-Language");
        if (lang != null && lang.length() > 100) {
            return lang.substring(0, 100);
        }
        return lang;
    }
}
