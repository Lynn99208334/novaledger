package com.example.novaledger.integration;

import com.example.novaledger.auth.entity.Tenant;
import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.entity.UserTenant;
import com.example.novaledger.auth.enums.UserTenantStatus;
import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.TenantRepository;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.auth.repository.UserTenantRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 切換帳本後，下一個請求要用新帳本。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TenantSwitchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private UserTenantRepository userTenantRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void should_use_new_tenant_when_switched() throws Exception {
        UserTenant membership = userTenantRepository.findAll().get(0);
        User user = userRepository.findById(membership.getUserId()).orElseThrow();
        Tenant other = new Tenant();
        other.setCode("SWITCH_TEST");
        other.setName("switch test");
        other.setType("FAMILY");
        other.setPlan("FREE");
        other.setOwnerUserId(user.getId());
        other.setStatus("ACTIVE");
        other = tenantRepository.save(other);
        UserTenant second = new UserTenant();
        second.setUserId(user.getId());
        second.setTenantId(other.getId());
        second.setRoleId(membership.getRoleId());
        second.setStatus(UserTenantStatus.ACTIVE);
        second.setJoinedAt(LocalDateTime.now());
        userTenantRepository.saveAndFlush(second);
        // 清掉快取，讓 second.getTenant() 重新讀取
        entityManager.clear();

        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(),
                membership.getTenantId(), List.of("ROLE_USER"),
                JwtTokenProvider.passwordVersion(user.getPassword()));

        Cookie switched = mockMvc.perform(post("/api/tenants/switch")
                        .cookie(new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":" + other.getId() + "}"))
                .andReturn().getResponse().getCookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE);

        assertThat(switched).isNotNull();
        assertThat(jwtTokenProvider.getTenantId(switched.getValue())).isEqualTo(other.getId());
        // 沿用同一個 jti（登出時新舊 token 一起作廢），且不延長登入時效
        assertThat(jwtTokenProvider.getJti(switched.getValue())).isEqualTo(jwtTokenProvider.getJti(token));
        assertThat(jwtTokenProvider.getClaims(switched.getValue()).getExpiration())
                .isEqualTo(jwtTokenProvider.getClaims(token).getExpiration());

        String body = mockMvc.perform(get("/api/tenants/my").cookie(switched))
                .andReturn().getResponse().getContentAsString();
        List<Integer> current = JsonPath.read(body, "$.data[?(@.current == true)].tenantId");
        assertThat(current).containsExactly(other.getId().intValue());
    }
}
