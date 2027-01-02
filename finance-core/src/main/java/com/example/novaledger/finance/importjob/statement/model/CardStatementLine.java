package com.example.novaledger.finance.importjob.statement.model;

import java.math.BigDecimal;
import java.time.LocalDate;

import lombok.Data;

/**
 * 帳單上的一列明細。摘要是 OCR 結果，可能有錯字，預覽畫面要能修改。
 */
@Data
public class CardStatementLine {
    /** 消費日；繳款列沒有 */
    private LocalDate consumptionDate;
    /** 入帳起息日 */
    private LocalDate postingDate;
    private String description;
    /** 台幣金額；退款與繳款為負數 */
    private BigDecimal amount;
    private String cardLast4;
    /** 消費地，例如 TW、US */
    private String place;
    private String foreignCurrency;
    private BigDecimal foreignAmount;
    private StatementLineType type;
    /** 摘要帶「02-06」這種期數 */
    private boolean installment;

    // 在帳單 PDF 上的位置，OCR 與除錯用
    private int page;
    private float y;

    /**
     * 記帳用的日期：分期每期的消費日都是原刷卡日，要用入帳日才會落在當期。
     */
    public LocalDate effectiveDate() {
        if (installment || consumptionDate == null) {
            return postingDate;
        }
        return consumptionDate;
    }
}
