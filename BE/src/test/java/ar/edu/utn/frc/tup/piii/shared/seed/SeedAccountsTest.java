package ar.edu.utn.frc.tup.piii.shared.seed;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Migración V61 y reactivación de las cuentas sembradas, sobre H2 en modo PostgreSQL. */
class SeedAccountsTest {

    private SingleConnectionDataSource dataSource;
    private JdbcTemplate jdbc;
    private String masterHash;
    private String e2eHash;

    @BeforeEach
    void setUp() throws IOException {
        masterHash = seededHash("V31__master_account.sql");
        e2eHash = seededHash("V55__e2e_test_user.sql");
        dataSource = new SingleConnectionDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "", true);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE users (id BIGINT PRIMARY KEY, username VARCHAR(50), "
                + "email VARCHAR(100), password_hash VARCHAR(255), updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE refresh_tokens (user_id BIGINT, revoked_at TIMESTAMP, "
                + "revocation_reason VARCHAR(50))");
        jdbc.execute("CREATE TABLE trusted_ips (user_id BIGINT, expires_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE two_factor_challenges (user_id BIGINT, expires_at TIMESTAMP)");
    }

    @AfterEach
    void tearDown() {
        dataSource.destroy();
    }

    @Test
    void migration_disablesSeedAccountsThatKeepThePublishedPassword() {
        insertUser(1, "master", masterHash);
        insertUser(2, "e2e_tester", e2eHash);

        migrate();

        assertThat(passwordHash(1)).isNotEqualTo(masterHash).doesNotStartWith("$2");
        assertThat(passwordHash(2)).isNotEqualTo(e2eHash).doesNotStartWith("$2");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(2);
    }

    @Test
    void migration_closesSessionsAndTrustedIpsOfDisabledAccounts() {
        insertUser(1, "master", masterHash);
        insertSession(1);

        migrate();

        assertThat(openSessions(1)).isZero();
        assertThat(activeRows("trusted_ips", 1)).isZero();
        assertThat(activeRows("two_factor_challenges", 1)).isZero();
    }

    @Test
    void migration_leavesAloneAccountsWhosePasswordWasChanged() {
        insertUser(1, "master", "$2a$10$otraContrasena");
        insertUser(3, "ash", "$2a$10$deAsh");
        insertSession(1);
        insertSession(3);

        migrate();

        assertThat(passwordHash(1)).isEqualTo("$2a$10$otraContrasena");
        assertThat(passwordHash(3)).isEqualTo("$2a$10$deAsh");
        assertThat(openSessions(1)).isEqualTo(1);
        assertThat(activeRows("trusted_ips", 3)).isEqualTo(1);
    }

    @Test
    void runner_isOffByDefault() {
        insertUser(1, "master", masterHash);
        insertUser(2, "e2e_tester", e2eHash);
        migrate();

        new SeedAccountsRunner(jdbc, false, false).run(null);

        assertThat(passwordHash(1)).isNotEqualTo(masterHash);
        assertThat(passwordHash(2)).isNotEqualTo(e2eHash);

        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        assertThat(yaml.getObject().getProperty("codemon.seed-accounts.master-enabled"))
                .isEqualTo("${DEMO_MASTER_ACCOUNT:false}");
        assertThat(yaml.getObject().get("codemon.seed-accounts.e2e-enabled")).isEqualTo(false);
    }

    @Test
    void runner_enablesOnlyTheRequestedAccount() {
        insertUser(1, "master", masterHash);
        insertUser(2, "e2e_tester", e2eHash);
        migrate();

        new SeedAccountsRunner(jdbc, true, false).run(null);
        assertThat(passwordHash(1)).isEqualTo(masterHash);
        assertThat(passwordHash(2)).isNotEqualTo(e2eHash);

        new SeedAccountsRunner(jdbc, false, true).run(null);
        assertThat(passwordHash(2)).isEqualTo(e2eHash);
    }

    @Test
    void runner_doesNotOverwriteAPasswordSetByTheOwner() {
        insertUser(1, "master", "$2a$10$otraContrasena");

        new SeedAccountsRunner(jdbc, true, true).run(null);

        assertThat(passwordHash(1)).isEqualTo("$2a$10$otraContrasena");
    }

    private static String seededHash(String migration) throws IOException {
        String sql = new ClassPathResource("db/migration/" + migration)
                .getContentAsString(StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("'(\\$2[aby]\\$[^']+)'").matcher(sql);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private void migrate() {
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V61__disable_seed_accounts.sql")).execute(dataSource);
    }

    private void insertUser(long id, String username, String hash) {
        jdbc.update("INSERT INTO users (id, username, email, password_hash) VALUES (?, ?, ?, ?)",
                id, username, ("e2e_tester".equals(username) ? "e2e" : username) + "@codemon.local", hash);
    }

    private void insertSession(long userId) {
        Timestamp nextWeek = Timestamp.valueOf(LocalDateTime.now().plusDays(7));
        jdbc.update("INSERT INTO refresh_tokens (user_id) VALUES (?)", userId);
        jdbc.update("INSERT INTO trusted_ips VALUES (?, ?)", userId, nextWeek);
        jdbc.update("INSERT INTO two_factor_challenges VALUES (?, ?)", userId, nextWeek);
    }

    private String passwordHash(long id) {
        return jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
    }

    private int openSessions(long userId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
                Integer.class, userId);
    }

    /** Vigentes según el reloj de la aplicación, que puede ir horas detrás del de la base. */
    private int activeRows(String table, long userId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE user_id = ? AND expires_at > ?",
                Integer.class, userId, Timestamp.valueOf(LocalDateTime.now().minusHours(14)));
    }
}
