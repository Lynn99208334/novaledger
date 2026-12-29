package com.example.novaledger.integration;

import com.example.novaledger.common.security.AuthenticatedUserPrincipal;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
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

    @Test
    void should_render_masked_account_number_when_listing_accounts() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        String original = account.getAccountNumber();
        account.setAccountNumber("98765432101234");
        userAccountRepository.save(account);

        SecurityContext context = new SecurityContextImpl(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(account.getUserId(), "user", account.getTenantId(),
                        List.of("ROLE_USER"), "test-jti"),
                null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        try {
            mockMvc.perform(get("/accounts").session(session))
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
