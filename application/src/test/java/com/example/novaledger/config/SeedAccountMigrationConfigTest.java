package com.example.novaledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class SeedAccountMigrationConfigTest {

    private static final String KEY = "spring.flyway.placeholders.disable_seed_accounts";

    @Test
    void should_disable_seed_accounts_when_prod_profile() throws Exception {
        assertThat(load("application-prod.properties").getProperty(KEY)).isEqualTo("1");
    }

    @Test
    void should_keep_seed_accounts_when_base_profile() throws Exception {
        assertThat(load("application.properties").getProperty(KEY)).isEqualTo("0");
    }

    @Test
    void should_only_disable_not_delete_when_migration_runs() throws Exception {
        String sql;
        try (InputStream in = new ClassPathResource("db/migration/V22__disable_seed_accounts_in_prod.sql").getInputStream()) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8).toUpperCase();
        }
        assertThat(sql).contains("SET ENABLED = FALSE").contains("${DISABLE_SEED_ACCOUNTS} = 1");
        assertThat(sql).doesNotContain("DELETE");
    }

    private Properties load(String name) throws Exception {
        Properties props = new Properties();
        try (InputStream in = new ClassPathResource(name).getInputStream()) {
            props.load(in);
        }
        return props;
    }
}
