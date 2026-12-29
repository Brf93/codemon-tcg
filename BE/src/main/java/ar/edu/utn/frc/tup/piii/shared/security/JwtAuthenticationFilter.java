package ar.edu.utn.frc.tup.piii.shared.security;

import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.JwtBlacklistService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtTokenProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    // Lo que una cuenta sin verificar puede pedir: verificarse, salir y las rutas publicas.
    private static final List<String> OPEN_WITHOUT_VERIFIED_EMAIL = List.of(
            "/api/auth/**", "/api/cards/**", "/api/home/**", "/api/decks/starters",
            "/api/payments/webhook", "/api/payments/coin-packages",
            "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/actuator/**",
            "/oauth2/**", "/login/oauth2/**", "/ws/**", "/error");
    private static final AntPathMatcher PATHS = new AntPathMatcher();

    private final JwtTokenProvider jwtTokenProvider;
    private final JwtBlacklistService jwtBlacklistService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = extractToken(request);

        if (token != null && jwtTokenProvider.validateToken(token)) {
            String jti = jwtTokenProvider.extractJti(token);

            if (jwtBlacklistService.isBlacklisted(jti)) {
                if ("DISPLACED".equals(jwtBlacklistService.getBlacklistReason(jti))) {
                    writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "SESSION_DISPLACED",
                            "Tu sesión fue cerrada porque iniciaste sesión desde otro dispositivo.");
                    return;
                }
                // Otras razones (logout normal): no setear auth, Spring devuelve 401
            } else {
                try {
                    Long userId = jwtTokenProvider.extractUserId(token);
                    UserDetails user = userRepository.findById(userId).orElse(null);
                    if (user != null && !user.isEnabled() && !isOwnAccountQuery(request)) {
                        // Sin correo verificado: las rutas abiertas siguen como anonimas, el resto se niega.
                        if (!isOpenPath(request)) {
                            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden", "Email not verified");
                            return;
                        }
                    } else if (user != null) {
                        UsernamePasswordAuthenticationToken auth =
                                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                        auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                } catch (Exception e) {
                    log.debug("Could not authenticate from JWT: {}", e.getMessage());
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private boolean isOwnAccountQuery(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) && "/api/users/me".equals(path(request));
    }

    private boolean isOpenPath(HttpServletRequest request) {
        String path = path(request);
        return OPEN_WITHOUT_VERIFIED_EMAIL.stream().anyMatch(pattern -> PATHS.match(pattern, path));
    }

    private String path(HttpServletRequest request) {
        return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }

    private void writeError(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                "{\"timestamp\":\"" + LocalDateTime.now() + "\"," +
                "\"status\":" + status + "," +
                "\"error\":\"" + error + "\"," +
                "\"message\":\"" + message + "\"}");
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}
