package com.example.novaledger.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class SeedAccountsEnabledIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void should_keep_seed_accounts_enabled_when_not_prod() {
        Integer disabled = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE USERNAME IN ('sys_admin','alice','bob','son') AND ENABLED = FALSE",
                Integer.class);

        assertThat(disabled).isZero();
    }
}
