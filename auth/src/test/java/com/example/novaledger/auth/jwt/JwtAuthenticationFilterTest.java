package com.example.novaledger.auth.jwt;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.auth.service.RedisBlacklistService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {

    private static final String OLD_HASH = "$2a$10$oldhash";

    private JwtTokenProvider provider;
    private UserRepository userRepository;
    private RedisBlacklistService blacklist;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        provider = new JwtTokenProvider("test-secret-key-must-be-long-enough-32chars", 3600000L, 604800000L);
        userRepository = mock(UserRepository.class);
        blacklist = mock(RedisBlacklistService.class);
        when(blacklist.isBlacklisted(anyString())).thenReturn(false);
        filter = new JwtAuthenticationFilter(provider, blacklist, userRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private User user(boolean enabled, String hash) {
        User u = new User();
        u.setEnabled(enabled);
        u.setPassword(hash);
        return u;
    }

    private String token(String hash) {
        return provider.generateAccessToken(1L, "alice", 1L, List.of("ROLE_USER"),
                JwtTokenProvider.passwordVersion(hash));
    }

    private MockHttpServletResponse run(String bearer) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/accounts");
        request.addHeader("Authorization", "Bearer " + bearer);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void should_authenticate_when_user_enabled_and_password_unchanged() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(true, OLD_HASH)));

        run(token(OLD_HASH));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void should_reject_with_401_when_user_disabled_after_token_issued() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(false, OLD_HASH)));

        MockHttpServletResponse response = run(token(OLD_HASH));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void should_reject_with_401_when_password_changed_after_token_issued() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(true, "$2a$10$newhash")));

        MockHttpServletResponse response = run(token(OLD_HASH));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void should_reject_when_token_has_no_password_version() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(true, OLD_HASH)));
        String legacy = provider.generateAccessToken(1L, "alice", 1L, List.of("ROLE_USER"));

        MockHttpServletResponse response = run(legacy);

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void should_clear_cookie_and_redirect_when_cookie_token_revoked() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(false, OLD_HASH)));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/page/dashboard");
        request.setCookies(new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token(OLD_HASH)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getRedirectedUrl()).isEqualTo("/page/login");
        assertThat(response.getCookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE).getMaxAge()).isZero();
    }
}
