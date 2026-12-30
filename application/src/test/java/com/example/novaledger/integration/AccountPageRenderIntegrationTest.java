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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 實際渲染帳戶頁：樣板運算式的錯誤只有渲染時才會出現。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountPageRenderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository userAccountRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;

    @Test
    void should_render_masked_account_number_when_listing_accounts() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        String original = account.getAccountNumber();
        account.setAccountNumber("98765432101234");
        userAccountRepository.save(account);

        User user = userRepository.findById(account.getUserId()).orElseThrow();
        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(),
                account.getTenantId(), List.of("ROLE_USER"),
                JwtTokenProvider.passwordVersion(user.getPassword()));

        try {
            mockMvc.perform(get("/accounts")
                            .cookie(new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-account-number-masked")))
                    .andExpect(content().string(containsString("1234")))
                    .andExpect(content().string(not(containsString("98765432101234"))));
        } finally {
            account = userAccountRepository.findById(account.getId()).orElseThrow();
            account.setAccountNumber(original);
            userAccountRepository.save(account);
        }
    }
}
