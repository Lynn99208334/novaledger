package com.example.novaledger.finance.importjob.entity;

import com.example.novaledger.common.entity.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "upload_jobs")
public class UploadJob extends BaseTenantEntity {

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "job_type", nullable = false, length = 50)
    private String jobType;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "total_count")
    private Integer totalCount;

    @Column(name = "success_count")
    private Integer successCount;

    @Column(name = "fail_count")
    private Integer failCount;

    @Column(name = "dup_count")
    private Integer dupCount;

    @Column(name = "fail_reason", length = 200)
    private String failReason;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "detected_account_number", length = 50)
    private String detectedAccountNumber;

    @Column(name = "detected_format_id")
    private Long detectedFormatId;

    @Column(name = "parser_key", length = 100)
    private String parserKey;

    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "credit_card_id")
    private Long creditCardId;

    /** 帳單月份，yyyy-MM */
    @Column(name = "statement_month", length = 7)
    private String statementMonth;

    @Column(name = "statement_total", precision = 15, scale = 2)
    private java.math.BigDecimal statementTotal;

    @Column(name = "reconciled")
    private Boolean reconciled;

    public UploadJob() {}

    public Long getCreditCardId() { return creditCardId; }
    public void setCreditCardId(Long creditCardId) { this.creditCardId = creditCardId; }

    public String getStatementMonth() { return statementMonth; }
    public void setStatementMonth(String statementMonth) { this.statementMonth = statementMonth; }

    public java.math.BigDecimal getStatementTotal() { return statementTotal; }
    public void setStatementTotal(java.math.BigDecimal statementTotal) { this.statementTotal = statementTotal; }

    public Boolean getReconciled() { return reconciled; }
    public void setReconciled(Boolean reconciled) { this.reconciled = reconciled; }

    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

    public String getJobType() { return jobType; }
    public void setJobType(String jobType) { this.jobType = jobType; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Integer getTotalCount() { return totalCount; }
    public void setTotalCount(Integer totalCount) { this.totalCount = totalCount; }

    public Integer getSuccessCount() { return successCount; }
    public void setSuccessCount(Integer successCount) { this.successCount = successCount; }

    public Integer getFailCount() { return failCount; }
    public void setFailCount(Integer failCount) { this.failCount = failCount; }

    public Integer getDupCount() { return dupCount; }
    public void setDupCount(Integer dupCount) { this.dupCount = dupCount; }

    public String getFailReason() { return failReason; }
    public void setFailReason(String failReason) { this.failReason = failReason; }

    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }

    public String getDetectedAccountNumber() { return detectedAccountNumber; }
    public void setDetectedAccountNumber(String detectedAccountNumber) { this.detectedAccountNumber = detectedAccountNumber; }

    public Long getDetectedFormatId() { return detectedFormatId; }
    public void setDetectedFormatId(Long detectedFormatId) { this.detectedFormatId = detectedFormatId; }

    public String getParserKey() { return parserKey; }
    public void setParserKey(String parserKey) { this.parserKey = parserKey; }

    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
}