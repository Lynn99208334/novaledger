package com.example.novaledger.finance.importjob.statement.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 一份信用卡帳單：帳單上方的總額與明細，以及核對結果。
 */
@Data
public class CardStatement {
    private String bankCode;
    private LocalDate closingDate;
    private YearMonth statementMonth;
    private BigDecimal previousBalance;
    /** 本期新增（消費、手續費） */
    private BigDecimal newCharges;
    /** 已繳款金額 */
    private BigDecimal paidAmount;
    /** 調整／退款（正數） */
    private BigDecimal adjustments;
    /** 本期應繳 */
    private BigDecimal totalDue;
    private List<CardStatementLine> lines = new ArrayList<>();
    /** 核對有沒有通過；沒通過不可自動匯入 */
    private boolean reconciled;
    /** 核對不符或解析不了的列，給使用者看的原因 */
    private List<String> problems = new ArrayList<>();
}
