package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.auth.service.AccountSessionService;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.AuthTokenService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtBlacklistService;
import ar.edu.utn.frc.tup.piii.auth.service.JwtTokenProvider;
import ar.edu.utn.frc.tup.piii.auth.service.LoginEventService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuth2UserService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.auth.service.TwoFactorService;
import ar.edu.utn.frc.tup.piii.decks.service.DeckService;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import jakarta.persistence.EntityManagerFactory;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

/**
 * Servicios de autenticacion reales con las transacciones de Spring y JPA sobre H2.
 * El correo, Redis y los mazos son dobles.
 */
final class AuthTransactionContext {

    private AuthTransactionContext() {
    }

    static AnnotationConfigApplicationContext start() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "codemon.jwt.secret", UUID.randomUUID().toString() + UUID.randomUUID(),
                "codemon.jwt.expiry-ms", "900000",
                "codemon.jwt.refresh-expiry-ms", "604800000",
                "spring.mail.username", "juego@example.invalid")));
        context.register(Config.class, OAuth2UserService.class, AccountSessionService.class, AuthService.class, AuthTokenService.class, TwoFactorService.class,
                EmailVerificationService.class, PasswordResetService.class, LoginEventService.class,
                JwtTokenProvider.class);
        context.registerBean(EmailService.class, () -> Mockito.mock(EmailService.class));
        context.registerBean(JwtBlacklistService.class, () -> Mockito.mock(JwtBlacklistService.class));
        context.registerBean(DeckService.class, () -> Mockito.mock(DeckService.class));
        context.registerBean(CodemonMetrics.class, () -> Mockito.mock(CodemonMetrics.class));
        context.refresh();
        return context;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    @EnableJpaRepositories(basePackageClasses = UserRepository.class)
    static class Config {

        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(
                    "jdbc:h2:mem:auth-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan("ar.edu.utn.frc.tup.piii.auth.entity");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.getJpaPropertyMap().put("hibernate.hbm2ddl.auto", "create-drop");
            factory.getJpaPropertyMap().put("hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy");
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }
}
