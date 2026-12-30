package com.example.novaledger.integration.auth;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class FormLoginDisabledIntegrationTest {

    @Autowired
    private FilterChainProxy filterChainProxy;

    @Test
    void should_not_register_form_login_filter_when_unused_login_endpoint() {
        var filters = filterChainProxy.getFilters("/login");

        assertThat(filters).isNotNull();
        assertThat(filters).noneMatch((Filter f) -> f instanceof UsernamePasswordAuthenticationFilter);
    }
}
