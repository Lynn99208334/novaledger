package com.example.novaledger.finance.account.service;

import com.example.novaledger.common.tenant.AuthContext;
import com.example.novaledger.finance.account.dto.CreateAccountRequest;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.enums.AccountType;
import com.example.novaledger.finance.account.repository.AccountBalanceRepository;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.bank.repository.BankRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private AccountBalanceRepository accountBalanceRepository;
    @Mock private AuthContext authContext;
    @Mock private BankRepository bankRepository;

    private AccountService accountService;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        accountService = new AccountService(userAccountRepository, accountBalanceRepository,
                authContext, new ObjectMapper(), bankRepository);
        account = new UserAccount();
        account.setId(10L);
        account.setAccountNumber("01312345678");
        when(authContext.getCurrentTenantId()).thenReturn(1L);
        when(userAccountRepository.findByTenantIdAndUserIdAndDeletedAtIsNull(1L, 2L)).thenReturn(List.of(account));
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(i -> i.getArgument(0));
    }

    private CreateAccountRequest request(String accountNumber) {
        CreateAccountRequest r = new CreateAccountRequest();
        r.setAccountType(AccountType.BANK);
        r.setCurrencyCode("TWD");
        r.setAccountNumber(accountNumber);
        return r;
    }

    @Test
    void should_keep_account_number_when_update_with_blank_account_number() {
        accountService.updateAccount(2L, 10L, request(null));
        assertThat(account.getAccountNumber()).isEqualTo("01312345678");

        accountService.updateAccount(2L, 10L, request("  "));
        assertThat(account.getAccountNumber()).isEqualTo("01312345678");
    }

    @Test
    void should_replace_account_number_when_update_with_new_value() {
        accountService.updateAccount(2L, 10L, request("99998888"));
        assertThat(account.getAccountNumber()).isEqualTo("99998888");
    }
}
