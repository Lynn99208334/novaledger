package com.example.novaledger.finance.importjob.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class CardPaymentDetectorTest {

    @ParameterizedTest
    @ValueSource(strings = {"自動扣繳信用卡費", "中信卡費", "信用卡款-CTBC", "網銀繳信用卡", "繳卡費 0123", "CTBC CARD PAYMENT"})
    void should_detect_card_payment_when_memo_has_keyword(String memo) {
        assertThat(CardPaymentDetector.isCardPayment(memo)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"中信卡", "全家便利商店", "悠遊卡加值", "薪資轉入"})
    void should_not_detect_when_memo_is_ordinary(String memo) {
        assertThat(CardPaymentDetector.isCardPayment(memo)).isFalse();
    }

    @Test
    void should_return_false_when_memo_is_null() {
        assertThat(CardPaymentDetector.isCardPayment(null)).isFalse();
    }
}
