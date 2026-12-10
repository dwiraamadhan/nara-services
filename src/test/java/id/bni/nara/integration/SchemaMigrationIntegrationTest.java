package id.bni.nara.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class SchemaMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldCreateAll27Tables48ForeignKeysAnd3Views() {
        Integer tableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_tables WHERE table_name <> 'flyway_schema_history'",
                Integer.class
        );
        // V1: 24 core tables + V6: EWALLET_PROVIDERS, BADGE_DEFINITIONS, QUEST_TEMPLATES
        assertThat(tableCount).isEqualTo(27);

        Integer fkCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_constraints WHERE constraint_type = 'R'",
                Integer.class
        );
        // V1: 43 FKs + V6: 5 FKs to the admin master tables
        assertThat(fkCount).isEqualTo(48);

        Integer viewCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_views WHERE view_name IN ('V_ALL_TRANSACTIONS', 'V_TRANSFER_DRAFT_STATE', 'V_EWALLET_DRAFT_STATE')",
                Integer.class
        );
        assertThat(viewCount).isEqualTo(3);
    }

    @Test
    void shouldSeedSyntheticCustomerAdminAndTransactions() {
        Integer usersCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM USERS WHERE id IN ('usr_01', 'usr_admin_01')",
                Integer.class
        );
        assertThat(usersCount).isEqualTo(2);

        String customerRole = jdbcTemplate.queryForObject(
                "SELECT role FROM USERS WHERE id = 'usr_01'",
                String.class
        );
        String adminRole = jdbcTemplate.queryForObject(
                "SELECT role FROM USERS WHERE id = 'usr_admin_01'",
                String.class
        );
        assertThat(customerRole).isEqualTo("CUSTOMER");
        assertThat(adminRole).isEqualTo("ADMIN");

        Integer successTxCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_all_transactions WHERE user_id = 'usr_01'",
                Integer.class
        );
        assertThat(successTxCount).isGreaterThanOrEqualTo(20);
    }

    @Test
    void shouldRejectUpdateAndDeleteOnAppendOnlyTablesViaTriggers() {
        assertThatThrownBy(() ->
                jdbcTemplate.update("UPDATE ACCOUNT_LEDGER_ENTRIES SET amount = 1 WHERE account_id = 'acc_01' AND ROWNUM = 1")
        )
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ORA-20001");

        assertThatThrownBy(() ->
                jdbcTemplate.update("DELETE FROM ACCOUNT_LEDGER_ENTRIES WHERE account_id = 'acc_01' AND ROWNUM = 1")
        )
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ORA-20001");
    }
}
