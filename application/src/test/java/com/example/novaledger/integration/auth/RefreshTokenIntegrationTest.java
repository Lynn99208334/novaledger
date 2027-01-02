package com.example.novaledger.integration.auth;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** POST /api/auth/refresh：換發、用過即作廢、類型檢查、登出／停用／改密碼後拒絕。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RefreshTokenIntegrationTest {

    private static final String EMAIL = "admin@novaledger.dev";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;

    private String accessToken;
    private String refreshToken;

    @BeforeEach
    void login() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        accessToken = JsonPath.read(body, "$.accessToken");
        refreshToken = JsonPath.read(body, "$.refreshToken");
    }

    private int refresh(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + token + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void should_return_new_tokens_that_work_when_refresh_token_valid() throws Exception {
        String body = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andReturn().getResponse().getContentAsString();

        String newAccess = JsonPath.read(body, "$.accessToken");
        String newRefresh = JsonPath.read(body, "$.refreshToken");
        assertThat(newAccess).isNotEqualTo(accessToken);
        assertThat(newRefresh).isNotEqualTo(refreshToken);
        int status = mockMvc.perform(get("/api/tenants/my").header("Authorization", "Bearer " + newAccess))
                .andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(200);
        assertThat(refresh(newRefresh)).isEqualTo(200);
    }

    @Test
    void should_return_401_when_refresh_token_used_twice() throws Exception {
        assertThat(refresh(refreshToken)).isEqualTo(200);

        assertThat(refresh(refreshToken)).isEqualTo(401);
    }

    @Test
    void should_return_401_when_access_token_used_as_refresh_token() throws Exception {
        assertThat(refresh(accessToken)).isEqualTo(401);
    }

    @Test
    void should_return_401_when_token_is_garbage() throws Exception {
        assertThat(refresh("not-a-jwt")).isEqualTo(401);
    }

    @Test
    void should_not_authenticate_api_when_refresh_token_used_as_access_token() throws Exception {
        int status = mockMvc.perform(get("/api/tenants/my").header("Authorization", "Bearer " + refreshToken))
                .andReturn().getResponse().getStatus();

        assertThat(status).isIn(401, 403);
    }

    @Test
    void should_return_401_when_logged_out() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                .cookie(new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, accessToken)));

        assertThat(refresh(refreshToken)).isEqualTo(401);
    }

    @Test
    void should_return_401_when_user_disabled() throws Exception {
        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        user.setEnabled(false);
        userRepository.saveAndFlush(user);

        assertThat(refresh(refreshToken)).isEqualTo(401);
    }

    @Test
    void should_return_401_when_password_changed() throws Exception {
        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        user.setPassword("$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ01234");
        userRepository.saveAndFlush(user);

        assertThat(refresh(refreshToken)).isEqualTo(401);
    }

    @Autowired
    private com.example.novaledger.service.AdminUserService adminUserService;

    @Test
    void should_return_401_when_refresh_token_from_before_disable_used_after_reenable() throws Exception {
        disableThenEnable();

        assertThat(refresh(refreshToken)).isEqualTo(401);
    }

    @Test
    void should_return_401_when_access_token_from_before_disable_used_after_reenable() throws Exception {
        disableThenEnable();

        int status = mockMvc.perform(get("/api/tenants/my").header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(401);
    }

    @Test
    void should_login_normally_when_reenabled_after_disable() throws Exception {
        disableThenEnable();

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        String newAccess = JsonPath.read(body, "$.accessToken");
        int status = mockMvc.perform(get("/api/tenants/my").header("Authorization", "Bearer " + newAccess))
                .andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(200);
    }

    /** 測試帳號是系統管理員、不能停用，先暫時改成一般使用者（測試交易會 rollback）。 */
    private void disableThenEnable() {
        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        user.setSystemAdmin(false);
        userRepository.saveAndFlush(user);
        adminUserService.disableUser(user.getId());
        adminUserService.enableUser(user.getId());
    }
}
