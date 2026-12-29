package ar.edu.utn.frc.tup.piii.shared.ratelimit;

import ar.edu.utn.frc.tup.piii.shared.net.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private record Rule(String label, int limit, int windowSeconds) {
    }

    // Se identifica por el patron del controlador que atiende el pedido, no por el texto recibido.
    private static final Map<String, Rule> RULES = Map.of(
        "/api/auth/login",              new Rule("login", 10, 60),
        "/api/auth/register",           new Rule("register", 5, 60),
        "/api/auth/2fa/verify",         new Rule("2fa-verify", 10, 60),
        "/api/auth/verify-email",       new Rule("verify-email", 10, 60),
        "/api/auth/resend-code",        new Rule("resend-code", 3, 60),
        "/api/auth/forgot-password",    new Rule("forgot-password", 3, 60),
        "/api/auth/verify-reset-code",  new Rule("verify-reset-code", 10, 60),
        "/api/auth/reset-password",     new Rule("reset-password", 5, 60),
        "/api/payments/preference",     new Rule("preference", 3, 60)
    );

    private final RateLimitService rateLimitService;

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) throws Exception {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        Rule rule = pattern == null ? null : RULES.get(pattern.toString());
        if (rule == null) return true;

        String ip = ClientIp.from(request);

        if (!rateLimitService.isAllowed(rule.label(), ip, rule.limit(), rule.windowSeconds())) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            // "message" es el campo que muestran las pantallas de ingreso.
            response.getWriter().write("{\"error\":\"Too many requests. Please try again later.\","
                    + "\"message\":\"Too many requests. Please try again later.\"}");
            return false;
        }
        return true;
    }
}
