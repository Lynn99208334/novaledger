package com.example.novaledger.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    @Test
    void should_ignore_x_forwarded_for_header_when_resolve_ip() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "6.6.6.6");

        assertThat(ClientIpResolver.resolve(request)).isEqualTo("10.1.2.3");
    }
}
