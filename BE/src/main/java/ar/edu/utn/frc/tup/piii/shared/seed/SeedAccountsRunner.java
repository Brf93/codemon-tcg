package ar.edu.utn.frc.tup.piii.shared.seed;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Vuelve a habilitar las cuentas sembradas que la migración V61 deja sin poder ingresar.
 * Apagado por defecto: la cuenta {@code master} la enciende solo la demo local
 * (docker-compose.demo.yml) y la de pruebas, solo el perfil {@code e2e}.
 * Solo toca cuentas que siguen con el marcador de V61, nunca una contraseña propia.
 */
@Component
@Slf4j
public class SeedAccountsRunner implements ApplicationRunner {

    /** El mismo hash que insertan V31 y V55. */
    private static final String SEEDED_HASH = "$2y$10$hsxbkPHufi7kX0C.nVr1le2OflOzNWPjM5fYpnMWQ..Ogpbm3NLqe";

    private final JdbcTemplate jdbc;
    private final boolean masterEnabled;
    private final boolean e2eEnabled;

    public SeedAccountsRunner(JdbcTemplate jdbc,
                              @Value("${codemon.seed-accounts.master-enabled:false}") boolean masterEnabled,
                              @Value("${codemon.seed-accounts.e2e-enabled:false}") boolean e2eEnabled) {
        this.jdbc = jdbc;
        this.masterEnabled = masterEnabled;
        this.e2eEnabled = e2eEnabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (masterEnabled) {
            enable("!disabled:master");
        }
        if (e2eEnabled) {
            enable("!disabled:e2e");
        }
    }

    private void enable(String marker) {
        int enabled = jdbc.update("UPDATE users SET password_hash = ? WHERE password_hash = ?", SEEDED_HASH, marker);
        if (enabled > 0) {
            log.warn("Cuenta de prueba con contraseña pública habilitada ({}). Solo para uso local.", marker);
        }
    }
}
