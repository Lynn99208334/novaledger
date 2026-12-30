package com.example.novaledger.integration;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.entity.UserTenant;
import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.auth.repository.UserTenantRepository;
import com.example.novaledger.common.exception.ErrorCode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** R203：權限不足要回 403，不是 500。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AccessDeniedIntegrationTest {

    private static final String BODY = "{\"baseCurrency\":\"USD\",\"quoteCurrency\":\"TWD\",\"rate\":31.5}";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserTenantRepository userTenantRepository;

    private Cookie tokenFor(String role) {
        UserTenant membership = userTenantRepository.findAll().get(0);
        User user = userRepository.findById(membership.getUserId()).orElseThrow();
        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(),
                membership.getTenantId(), List.of(role),
                JwtTokenProvider.passwordVersion(user.getPassword()));
        return new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token);
    }

    @Test
    void should_return_403_when_normal_user_updates_exchange_rate() throws Exception {
        mockMvc.perform(put("/api/exchange-rates")
                        .cookie(tokenFor("ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.ACCESS_DENIED.getCode()))
                .andExpect(jsonPath("$.error.status").value(403));
    }

    @Test
    void should_update_exchange_rate_when_admin() throws Exception {
        mockMvc.perform(put("/api/exchange-rates")
                        .cookie(tokenFor("ROLE_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
