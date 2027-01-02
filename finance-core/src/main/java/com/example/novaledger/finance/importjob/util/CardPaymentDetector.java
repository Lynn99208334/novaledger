package com.example.novaledger.finance.importjob.util;

import java.util.List;
import java.util.Locale;

/**
 * 用扣款說明的關鍵字判斷「銀行帳戶扣信用卡費」。認錯時使用者可在交易頁手動改回支出。
 * 關鍵字刻意寫長一點（「中信卡」這種商店名不算），降低誤判。
 */
public final class CardPaymentDetector {

    private static final List<String> KEYWORDS = List.of(
            "卡費", "信用卡款", "信用卡費", "信用卡繳", "繳信用卡", "信用卡自動扣繳", "CARD PAYMENT");

    private CardPaymentDetector() {}

    public static boolean isCardPayment(String memo) {
        if (memo == null) {
            return false;
        }
        String text = memo.toUpperCase(Locale.ROOT);
        return KEYWORDS.stream().anyMatch(text::contains);
    }
}
