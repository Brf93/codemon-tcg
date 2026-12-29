package ar.edu.utn.frc.tup.piii.shared.ratelimit;

import ar.edu.utn.frc.tup.piii.auth.controller.AuthController;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.shared.config.WebMvcConfig;
import ar.edu.utn.frc.tup.piii.shop.controller.MpPaymentController;
import ar.edu.utn.frc.tup.piii.shop.service.MpPaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.net.URI;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** El limite, con el registro real de {@link WebMvcConfig} y el enrutado real de Spring MVC. */
class RateLimitRoutesTest {

    @Configuration
    @EnableWebMvc
    static class Mvc {
    }

    private AnnotationConfigWebApplicationContext context;
    private RateLimitService limits;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        limits = Mockito.mock(RateLimitService.class);
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Mvc.class, WebMvcConfig.class, RateLimitInterceptor.class,
                AuthController.class, MpPaymentController.class);
        context.addBeanFactoryPostProcessor(factory -> {
            factory.registerSingleton("rateLimitService", limits);
            factory.registerSingleton("authService", Mockito.mock(AuthService.class));
            factory.registerSingleton("emailVerificationService", Mockito.mock(EmailVerificationService.class));
            factory.registerSingleton("passwordResetService", Mockito.mock(PasswordResetService.class));
            factory.registerSingleton("mpPaymentService", Mockito.mock(MpPaymentService.class));
        });
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    void everyLimitedRouteIsRejectedOverTheLimitHoweverItIsWritten() throws Exception {
        Map<String, String> routes = Map.of(
                "/api/auth/%6Cogin", "login",
                "/api/auth/r%65gister", "register",
                "/api/auth/2fa/verify", "2fa-verify",
                "/api/auth/verify-email", "verify-email",
                "/api/auth/resend-code", "resend-code",
                "/api/auth/forgot-password", "forgot-password",
                "/api/auth/verify-reset-code", "verify-reset-code",
                "/api/auth/reset-password", "reset-password",
                "/api/payments/preference", "preference");

        for (Map.Entry<String, String> route : routes.entrySet()) {
            mvc.perform(post(URI.create(route.getKey())).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isTooManyRequests());
            Mockito.verify(limits).isAllowed(eq(route.getValue()), anyString(),
                    Mockito.anyInt(), Mockito.anyInt());
        }
    }
}
