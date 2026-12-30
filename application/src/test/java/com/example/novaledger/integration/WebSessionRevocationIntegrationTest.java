package com.example.novaledger.integration;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 登入狀態只認 JWT：Cookie 清掉或作廢後，同一個 session 不可再進得去。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebSessionRevocationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserAccountRepository userAccountRepository;

    @Test
    void should_not_stay_logged_in_when_cookie_is_gone_but_session_remains() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        User user = userRepository.findById(account.getUserId()).orElseThrow();
        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(),
                account.getTenantId(), List.of("ROLE_USER"),
                JwtTokenProvider.passwordVersion(user.getPassword()));
        MockHttpSession session = new MockHttpSession();

        int withCookie = mockMvc.perform(get("/accounts").session(session)
                        .cookie(new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token)))
                .andReturn().getResponse().getStatus();
        int sessionOnly = mockMvc.perform(get("/accounts").session(session))
                .andReturn().getResponse().getStatus();

        assertThat(withCookie).isEqualTo(200);
        assertThat(sessionOnly).isNotEqualTo(200);
    }

    @Test
    void should_accept_form_token_when_other_requests_happen_before_submit() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        User user = userRepository.findById(account.getUserId()).orElseThrow();
        Cookie cookie = new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE,
                jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(), account.getTenantId(),
                        List.of("ROLE_USER"), JwtTokenProvider.passwordVersion(user.getPassword())));
        MockHttpSession session = new MockHttpSession();

        String html = mockMvc.perform(get("/accounts/new").session(session).cookie(cookie))
                .andReturn().getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).isTrue();
        mockMvc.perform(get("/accounts").session(session).cookie(cookie));

        // 欄位刻意留空：只驗證通過防偽檢查後回到表單，不寫入資料
        mockMvc.perform(post("/accounts").session(session).cookie(cookie).param("_csrf", matcher.group(1)))
                .andExpect(status().isOk());
    }
}
