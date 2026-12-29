package ar.edu.utn.frc.tup.piii.shop.security;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Aplica V62 sobre las tablas previas, con datos repetidos ya cargados. */
class PaymentIntegrityMigrationTest {

    @Test
    void migration_keepsDuplicatedRowsAndBlocksNewOnes() {
        SingleConnectionDataSource dataSource =
                new SingleConnectionDataSource("jdbc:h2:mem:v62;MODE=PostgreSQL", "sa", "", true);
        try {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("create table mp_payments (id bigserial primary key, mp_payment_id bigint)");
            jdbc.execute("""
                    create table wallet_transactions (
                        id bigserial primary key, delta bigint not null, reason varchar(30) not null,
                        ref_table varchar(40), ref_id bigint,
                        constraint chk_wt_delta_nonzero check (delta <> 0))""");
            String credit = "insert into wallet_transactions (delta, reason, ref_table, ref_id) "
                    + "values (150, 'MP_PURCHASE', 'mp_payments', 1)";
            jdbc.update(credit);
            jdbc.update(credit);

            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V62__payment_integrity.sql"))
                    .execute(dataSource);

            assertThat(jdbc.queryForList(
                    "select idempotency_key from wallet_transactions order by id", String.class))
                    .containsExactly("mp-credit:1", null);
            assertThatThrownBy(() -> jdbc.update("insert into wallet_transactions "
                    + "(delta, reason, idempotency_key) values (150, 'MP_PURCHASE', 'mp-credit:1')"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            jdbc.update("insert into wallet_transactions (delta, reason) values (0, 'REFUND')");
            assertThatThrownBy(() -> jdbc.update(
                    "insert into wallet_transactions (delta, reason) values (0, 'MP_PURCHASE')"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            dataSource.destroy();
        }
    }
}
