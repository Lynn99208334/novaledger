package com.example.novaledger.finance.account.dto;

import com.example.novaledger.common.masking.MaskType;
import com.example.novaledger.common.masking.Sensitive;
import com.example.novaledger.common.util.SensitiveDataMasker;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.enums.AccountType;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AccountResponse {

    private Long id;
    private Long tenantId;
    private Long userId;
    private AccountType accountType;
    private String name;
    private String alias;
    private String currencyCode;
    private BigDecimal currentBalance;
    private BigDecimal initialBalance;
    private String bankCode;
    private String bankName;
    private Long branchId;
    @Sensitive(MaskType.ACCOUNT_NUMBER)
    private String accountNumber;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 給伺服器渲染的頁面用；樣板裡不能呼叫靜態方法。 */
    @JsonIgnore
    public String getAccountNumberMasked() {
        return SensitiveDataMasker.maskAccountNumber(accountNumber);
    }

    public static AccountResponse from(UserAccount account) {
        return from(account, null);
    }

    public static AccountResponse from(UserAccount account, String bankName) {
        AccountResponse dto = new AccountResponse();
        dto.setId(account.getId());
        dto.setTenantId(account.getTenantId());
        dto.setUserId(account.getUserId());
        dto.setAccountType(account.getAccountType());
        dto.setName(account.getName());
        dto.setAlias(account.getAlias());
        dto.setCurrencyCode(account.getCurrencyCode());
        dto.setCurrentBalance(account.getCurrentBalance());
        dto.setInitialBalance(account.getInitialBalance());
        dto.setBankCode(account.getBankCode());
        dto.setBankName(bankName);
        dto.setBranchId(account.getBranchId());
        dto.setAccountNumber(account.getAccountNumber());
        dto.setNotes(account.getNotes());
        dto.setCreatedAt(account.getCreatedAt());
        dto.setUpdatedAt(account.getUpdatedAt());
        return dto;
    }
}
