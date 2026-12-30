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
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.enums.AccountType;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.creditcard.entity.UserCreditCard;
import com.example.novaledger.finance.creditcard.repository.CreditCardRepository;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.transaction.entity.Transaction;
import com.example.novaledger.finance.transaction.repository.TransactionRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * R204：用帳本 B 的憑證存取帳本 A 的資料，一律回錯誤，且資料不變。
 * 同一個使用者同時是兩個帳本的成員，確認擋的是帳本而不是人。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CrossTenantAccessIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserTenantRepository userTenantRepository;
    @Autowired private UserAccountRepository accountRepository;
    @Autowired private CreditCardRepository cardRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private UploadJobRepository uploadJobRepository;
    @Autowired private EntityManager entityManager;

    private User user;
    private Long tenantA;
    private Long tenantB;
    private UserAccount accountA;
    private UserCreditCard cardA;
    private Transaction txA;
    private UploadJob jobA;
    private Cookie cookieB;

    @BeforeEach
    void setUp() {
        UserTenant membership = userTenantRepository.findAll().get(0);
        user = userRepository.findById(membership.getUserId()).orElseThrow();
        tenantA = membership.getTenantId();

        Tenant other = new Tenant();
        other.setCode("ISOLATION_B");
        other.setName("isolation b");
        other.setType("FAMILY");
        other.setPlan("FREE");
        other.setOwnerUserId(user.getId());
        other.setStatus("ACTIVE");
        tenantB = tenantRepository.save(other).getId();
        UserTenant second = new UserTenant();
        second.setUserId(user.getId());
        second.setTenantId(tenantB);
        second.setRoleId(membership.getRoleId());
        second.setStatus(UserTenantStatus.ACTIVE);
        second.setJoinedAt(LocalDateTime.now());
        userTenantRepository.save(second);

        accountA = new UserAccount();
        accountA.setTenantId(tenantA);
        accountA.setUserId(user.getId());
        accountA.setAccountType(AccountType.CASH);
        accountA.setName("A cash");
        accountA.setCurrencyCode("TWD");
        accountA.setCurrentBalance(new BigDecimal("1000.00"));
        accountA.setInitialBalance(new BigDecimal("1000.00"));
        accountA = accountRepository.save(accountA);

        cardA = new UserCreditCard();
        cardA.setTenantId(tenantA);
        cardA.setUserId(user.getId());
        cardA.setBankCode("004");
        cardA.setName("A card");
        cardA.setCurrencyCode("TWD");
        cardA.setCurrentBalance(new BigDecimal("500.00"));
        cardA = cardRepository.save(cardA);

        txA = new Transaction();
        txA.setTenantId(tenantA);
        txA.setUserId(user.getId());
        txA.setAccountId(accountA.getId());
        txA.setTxTypeCode("EXPENSE");
        txA.setTransactionDate(LocalDate.now());
        txA.setTotalAmount(new BigDecimal("100.00"));
        txA.setCurrencyCode("TWD");
        txA = transactionRepository.save(txA);

        jobA = new UploadJob();
        jobA.setTenantId(tenantA);
        jobA.setCreatedBy(user.getId());
        jobA.setJobType("ACCOUNT");
        jobA.setStatus("PENDING");
        jobA.setAccountId(accountA.getId());
        jobA = uploadJobRepository.save(jobA);

        entityManager.flush();
        entityManager.clear();

        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(),
                tenantB, List.of("ROLE_USER"), JwtTokenProvider.passwordVersion(user.getPassword()));
        cookieB = new Cookie(JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE, token);
    }

    private static final String ACCOUNT_BODY = "{\"accountType\":\"CASH\",\"name\":\"hacked\","
            + "\"currencyCode\":\"TWD\",\"initialBalance\":1}";

    @Test
    void should_not_update_or_delete_account_of_other_tenant() throws Exception {
        mockMvc.perform(put("/api/accounts/" + accountA.getId()).cookie(cookieB)
                        .contentType(MediaType.APPLICATION_JSON).content(ACCOUNT_BODY))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/accounts/" + accountA.getId()).cookie(cookieB))
                .andExpect(status().isNotFound());

        entityManager.clear();
        UserAccount after = accountRepository.findById(accountA.getId()).orElseThrow();
        assertThat(after.getName()).isEqualTo("A cash");
        assertThat(after.getDeletedAt()).isNull();
        assertThat(after.getCurrentBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    void should_not_list_account_of_other_tenant() throws Exception {
        String body = mockMvc.perform(get("/api/accounts").cookie(cookieB))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("A cash");
    }

    @Test
    void should_not_update_or_delete_credit_card_of_other_tenant() throws Exception {
        String cardBody = "{\"bankCode\":\"004\",\"name\":\"hacked\",\"currencyCode\":\"TWD\"}";
        int putStatus = mockMvc.perform(put("/api/cards/" + cardA.getId()).cookie(cookieB)
                        .contentType(MediaType.APPLICATION_JSON).content(cardBody))
                .andReturn().getResponse().getStatus();
        int deleteStatus = mockMvc.perform(delete("/api/cards/" + cardA.getId()).cookie(cookieB))
                .andReturn().getResponse().getStatus();
        assertThat(putStatus).isIn(400, 404);
        assertThat(deleteStatus).isEqualTo(404);

        entityManager.clear();
        UserCreditCard after = cardRepository.findById(cardA.getId()).orElseThrow();
        assertThat(after.getName()).isEqualTo("A card");
        assertThat(after.getDeletedAt()).isNull();
    }

    @Test
    void should_not_update_or_delete_transaction_of_other_tenant() throws Exception {
        String txBody = "{\"txTypeCode\":\"EXPENSE\",\"transactionDate\":\"" + LocalDate.now()
                + "\",\"totalAmount\":1,\"currencyCode\":\"TWD\",\"items\":[{\"amount\":1}]}";
        int putStatus = mockMvc.perform(put("/api/transactions/" + txA.getId()).cookie(cookieB)
                        .contentType(MediaType.APPLICATION_JSON).content(txBody))
                .andReturn().getResponse().getStatus();
        int deleteStatus = mockMvc.perform(delete("/api/transactions/" + txA.getId()).cookie(cookieB))
                .andReturn().getResponse().getStatus();
        assertThat(putStatus).isIn(400, 404);
        assertThat(deleteStatus).isEqualTo(404);

        entityManager.clear();
        Transaction after = transactionRepository.findById(txA.getId()).orElseThrow();
        assertThat(after.getTotalAmount()).isEqualByComparingTo("100.00");
        assertThat(after.getDeletedAt()).isNull();
        UserAccount account = accountRepository.findById(accountA.getId()).orElseThrow();
        assertThat(account.getCurrentBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    void should_not_read_or_confirm_import_job_of_other_tenant() throws Exception {
        mockMvc.perform(get("/api/import/jobs/" + jobA.getId() + "/status").cookie(cookieB))
                .andExpect(status().isNotFound());
        // 預覽與錯誤清單依帳本過濾，別人的任務只會得到空清單
        for (String path : List.of("/preview", "/errors")) {
            String body = mockMvc.perform(get("/api/import/jobs/" + jobA.getId() + path).cookie(cookieB))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(JsonPath.<List<Object>>read(body, "$.data")).isEmpty();
        }
        mockMvc.perform(post("/api/import/jobs/" + jobA.getId() + "/confirm").cookie(cookieB))
                .andExpect(status().isNotFound());
    }

    @Test
    void should_not_upload_import_to_account_of_other_tenant() throws Exception {
        long before = uploadJobRepository.count();
        MockMultipartFile file = new MockMultipartFile("file", "a.csv", "text/csv", "a,b\n1,2".getBytes());

        mockMvc.perform(multipart("/api/import/upload").file(file).cookie(cookieB)
                        .param("jobType", "ACCOUNT")
                        .param("bankCode", "CTBC")
                        .param("accountId", String.valueOf(accountA.getId())))
                .andExpect(status().isNotFound());

        assertThat(uploadJobRepository.count()).isEqualTo(before);
    }
}
