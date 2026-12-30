package com.example.novaledger.finance.account.service;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.common.logging.AuditContext;
import com.example.novaledger.common.logging.AuditLog;
import com.example.novaledger.common.logging.AuditType;
import com.example.novaledger.common.tenant.AuthContext;
import com.example.novaledger.finance.account.dto.AccountResponse;
import com.example.novaledger.finance.account.dto.CreateAccountRequest;
import com.example.novaledger.finance.account.entity.AccountBalance;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.AccountBalanceRepository;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.bank.repository.BankRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AccountService {

    private final UserAccountRepository userAccountRepository;
    private final AccountBalanceRepository accountBalanceRepository;
    private final AuthContext authContext;
    private final ObjectMapper objectMapper;
    private final BankRepository bankRepository;

    public AccountService(UserAccountRepository userAccountRepository,
                          AccountBalanceRepository accountBalanceRepository,
                          AuthContext authContext,
                          ObjectMapper objectMapper,
                          BankRepository bankRepository) {
        this.userAccountRepository = userAccountRepository;
        this.accountBalanceRepository = accountBalanceRepository;
        this.authContext = authContext;
        this.objectMapper = objectMapper;
        this.bankRepository = bankRepository;
    }

    @AuditLog(action = "CREATE_ACCOUNT", type = AuditType.CREATE)
    @Transactional
    public AccountResponse createAccount(Long userId, CreateAccountRequest request) {
        Long tenantId = authContext.getCurrentTenantId();

        UserAccount account = new UserAccount();
        account.setTenantId(tenantId);
        account.setUserId(userId);
        account.setAccountType(request.getAccountType());
        // name 由銀行名稱自動填入；若未選銀行則 fallback 到 alias 或 accountType
        String resolvedName = request.getBankName() != null ? request.getBankName()
                : (request.getAlias() != null ? request.getAlias() : request.getAccountType().getDisplayName());
        account.setName(resolvedName);
        account.setAlias(request.getAlias());
        account.setCurrencyCode(request.getCurrencyCode());
        account.setInitialBalance(request.getInitialBalance());
        account.setCurrentBalance(request.getInitialBalance());
        account.setBankCode(request.getBankCode());
        account.setBranchId(request.getBranchId());
        account.setAccountNumber(request.getAccountNumber());
        account.setNotes(request.getNotes());

        UserAccount saved = userAccountRepository.save(account);

        AccountBalance balance = new AccountBalance();
        balance.setTenantId(tenantId);
        balance.setAccountId(saved.getId());
        balance.setSnapshotDate(LocalDate.now());
        balance.setBalance(request.getInitialBalance());
        balance.setCurrencyCode(request.getCurrencyCode());
        accountBalanceRepository.save(balance);

        return AccountResponse.from(saved);
    }

    public List<AccountResponse> getAccounts(Long userId) {
        Long tenantId = authContext.getCurrentTenantId();
        // 一次撈所有銀行，避免 N+1
        var bankMap = bankRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(
                        b -> b.getBankCode(),
                        b -> b.getName()
                ));
        return userAccountRepository
                .findByTenantIdAndUserIdAndDeletedAtIsNull(tenantId, userId)
                .stream()
                .map(a -> AccountResponse.from(a, a.getBankCode() != null ? bankMap.get(a.getBankCode()) : null))
                .toList();
    }

    @AuditLog(action = "UPDATE_ACCOUNT", type = AuditType.UPDATE)
    @Transactional
    public AccountResponse updateAccount(Long userId, Long accountId, CreateAccountRequest request) {
        Long tenantId = authContext.getCurrentTenantId();
        UserAccount account = userAccountRepository
                .findByTenantIdAndUserIdAndDeletedAtIsNull(tenantId, userId)
                .stream()
                .filter(a -> a.getId().equals(accountId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_001));

        // 操作前先把舊資料存入 AuditContext
        try {
            AuditContext.setBeforeValue(objectMapper.writeValueAsString(AccountResponse.from(account)));
        } catch (Exception ignored) {}

        String resolvedName = request.getBankName() != null ? request.getBankName()
                : (request.getAlias() != null ? request.getAlias() : request.getAccountType().getDisplayName());
        account.setName(resolvedName);
        account.setAlias(request.getAlias());
        account.setCurrencyCode(request.getCurrencyCode());
        account.setBankCode(request.getBankCode());
        account.setBranchId(request.getBranchId());
        // 帳號欄留空代表不修改（頁面不再帶出完整帳號）
        if (request.getAccountNumber() != null && !request.getAccountNumber().isBlank()) {
            account.setAccountNumber(request.getAccountNumber());
        }
        account.setNotes(request.getNotes());

        return AccountResponse.from(userAccountRepository.save(account));
    }

    @AuditLog(action = "DELETE_ACCOUNT", type = AuditType.DELETE)
    @Transactional
    public void deleteAccount(Long userId, Long accountId) {
        Long tenantId = authContext.getCurrentTenantId();
        UserAccount account = userAccountRepository
                .findByTenantIdAndUserIdAndDeletedAtIsNull(tenantId, userId)
                .stream()
                .filter(a -> a.getId().equals(accountId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_001));

        // 操作前先把舊資料存入 AuditContext
        try {
            AuditContext.setBeforeValue(objectMapper.writeValueAsString(AccountResponse.from(account)));
        } catch (Exception ignored) {}

        account.setDeletedAt(LocalDateTime.now());
        userAccountRepository.save(account);
    }

    @Transactional
    public void toggleActive(Long userId, Long accountId) {
        Long tenantId = authContext.getCurrentTenantId();
        UserAccount account = userAccountRepository
                .findByTenantIdAndUserIdAndDeletedAtIsNull(tenantId, userId)
                .stream()
                .filter(a -> a.getId().equals(accountId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_001));
        userAccountRepository.save(account);
    }
}
