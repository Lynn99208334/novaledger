package com.example.novaledger.integration.auth;

import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.service.RedisBlacklistService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 登入 Cookie 效期要等於 JWT 效期；Redis 掛掉時登出仍成功。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthCookieAndRedisDownIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private RedisBlacklistService redisBlacklistService;
    @Value("${jwt.expiration}")
    private long jwtExpirationMillis;

    private MvcResult login() throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@novaledger.dev\",\"password\":\"password123\"}"))
                .andReturn();
    }

    @Test
    void should_set_cookie_max_age_to_jwt_expiration_when_login() throws Exception {
        MvcResult result = login();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        Cookie cookie = result.getResponse().getCookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.getMaxAge()).isEqualTo((int) (jwtExpirationMillis / 1000));
    }

    @Test
    void should_logout_successfully_when_redis_blacklist_write_fails() throws Exception {
        Cookie cookie = login().getResponse().getCookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE);
        doThrow(new RedisConnectionFailureException("down"))
                .when(redisBlacklistService).blacklist(anyString(), anyLong());

        MvcResult result = mockMvc.perform(post("/api/auth/logout").cookie(cookie)).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        Cookie cleared = result.getResponse().getCookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE);
        assertThat(cleared).isNotNull();
        assertThat(cleared.getMaxAge()).isZero();
    }
}
