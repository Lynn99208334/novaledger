package com.example.novaledger.finance.importjob.statement.model;

public enum StatementLineType {
    /** 一般消費（含分期） */
    EXPENSE,
    /** 退款（負數、有卡號末四碼） */
    REFUND,
    /** 繳款（負數、沒有卡號末四碼） */
    PAYMENT,
    /** 國外交易手續費等另列的費用 */
    FEE
}
