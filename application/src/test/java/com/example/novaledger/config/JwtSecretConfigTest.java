package com.example.novaledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class JwtSecretConfigTest {

    @Test
    void should_not_have_default_jwt_secret_when_base_properties_loaded() throws Exception {
        Properties props = load("application.properties");

        // 只能是 ${JWT_SECRET}，不能是 ${JWT_SECRET:預設值}
        assertThat(props.getProperty("jwt.secret")).isEqualTo("${JWT_SECRET}");
    }

    @Test
    void should_not_have_default_jwt_secret_when_prod_properties_loaded() throws Exception {
        Properties props = load("application-prod.properties");

        assertThat(props.getProperty("jwt.secret", "${JWT_SECRET}")).isEqualTo("${JWT_SECRET}");
    }

    private Properties load(String name) throws Exception {
        Properties props = new Properties();
        try (InputStream in = new ClassPathResource(name).getInputStream()) {
            props.load(in);
        }
        return props;
    }
}
