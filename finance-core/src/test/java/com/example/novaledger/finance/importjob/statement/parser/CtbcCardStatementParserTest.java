package com.example.novaledger.finance.importjob.statement.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.CardStatementLine;
import com.example.novaledger.finance.importjob.statement.model.StatementDocument;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importjob.statement.model.StatementWord;

/** 用自己編的假明細測；版面座標照中信帳單的欄位位置。 */
class CtbcCardStatementParserTest {

    private final CtbcCardStatementParser parser = new CtbcCardStatementParser();
    private final CardStatementParser.SummaryReader noOcr = (p, y, a, b) -> "";

    private static class Doc {
        final List<StatementWord> words = new ArrayList<>();

        Doc w(int page, float x0, float y, String text) {
            words.add(new StatementWord(page, x0, x0 + text.length() * 5f, y, text));
            return this;
        }

        /** 右對齊的金額：右邊界固定在 295 */
        Doc amount(int page, float y, String text) {
            words.add(new StatementWord(page, 295f - text.length() * 5f, 295f, y, text));
            return this;
        }

        Doc summary(int page, float y, String close, String... nums) {
            w(page, 19, y, close);
            float x = 108;
            for (String n : nums) {
                w(page, x, y, n);
                x += 85;
            }
            return this;
        }

        /** 消費列：消費日、入帳日、（摘要英文）、金額、末四碼、消費地 */
        Doc expense(int page, float y, String d1, String d2, String english, String amount, String place) {
            w(page, 13, y, d1);
            w(page, 64, y, d2);
            if (english != null) {
                w(page, 125, y, english);
            }
            amount(page, y, amount);
            w(page, 323, y, "9349");
            if (place != null) {
                w(page, 377, y, place);
            }
            return this;
        }

        Doc payment(int page, float y, String d, String amount) {
            w(page, 64, y, d);
            amount(page, y, amount);
            return this;
        }

        StatementDocument build() {
            return new StatementDocument(words);
        }
    }

    private Doc base() {
        return new Doc().w(1, 32, 426, "https://ctbc.tw/abc");
    }

    @Test
    void should_read_summary_and_detail_lines() {
        Doc d = base()
                .summary(2, 56, "115/01/11", "17,550", "21,539", "0", "17,550", "0", "+21,539")
                .payment(2, 96, "114/12/29", "-17,550")
                .expense(2, 106, "114/12/08", "114/12/11", "eTag", "2,550", "TW")
                .expense(2, 116, "114/12/10", "114/12/12", null, "18,989", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.getClosingDate()).isEqualTo(LocalDate.of(2026, 1, 11));
        assertThat(s.getStatementMonth()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(s.getPreviousBalance()).isEqualByComparingTo("17550");
        assertThat(s.getNewCharges()).isEqualByComparingTo("21539");
        assertThat(s.getPaidAmount()).isEqualByComparingTo("17550");
        assertThat(s.getAdjustments()).isEqualByComparingTo("0");
        assertThat(s.getTotalDue()).isEqualByComparingTo("21539");
        assertThat(s.getLines()).hasSize(3);

        CardStatementLine pay = s.getLines().get(0);
        assertThat(pay.getType()).isEqualTo(StatementLineType.PAYMENT);
        assertThat(pay.getAmount()).isEqualByComparingTo("-17550");
        assertThat(pay.getPostingDate()).isEqualTo(LocalDate.of(2025, 12, 29));
        assertThat(pay.getCardLast4()).isNull();

        CardStatementLine first = s.getLines().get(1);
        assertThat(first.getType()).isEqualTo(StatementLineType.EXPENSE);
        assertThat(first.getConsumptionDate()).isEqualTo(LocalDate.of(2025, 12, 8));
        assertThat(first.getPostingDate()).isEqualTo(LocalDate.of(2025, 12, 11));
        assertThat(first.getAmount()).isEqualByComparingTo("2550");
        assertThat(first.getCardLast4()).isEqualTo("9349");
        assertThat(first.getPlace()).isEqualTo("TW");
        assertThat(s.isReconciled()).isTrue();
    }

    @Test
    void should_keep_lines_on_continuation_page_without_heading() {
        Doc d = base()
                .summary(2, 56, "115/01/11", "0", "300", "0", "0", "0", "+300")
                .expense(2, 106, "115/01/02", "115/01/04", null, "100", "TW")
                .expense(3, 114, "115/01/05", "115/01/07", null, "200", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.getLines()).hasSize(2);
        assertThat(s.getLines().get(1).getPage()).isEqualTo(3);
        assertThat(s.isReconciled()).isTrue();
    }

    @Test
    void should_read_foreign_currency_and_classify_fee_after_foreign_row() {
        Doc d = base()
                .summary(2, 56, "115/01/11", "0", "670", "0", "0", "0", "+670")
                .expense(2, 438, "115/01/03", "115/01/05", "OPENAI", "660", "US")
                .w(2, 424, 438, "01/03").w(2, 470, 438, "USD").w(2, 549, 438, "21.00")
                .expense(2, 447, "115/01/03", "115/01/05", null, "10", null);

        CardStatement s = parser.parse(d.build(), noOcr);

        CardStatementLine foreign = s.getLines().get(0);
        assertThat(foreign.getForeignCurrency()).isEqualTo("USD");
        assertThat(foreign.getForeignAmount()).isEqualByComparingTo("21.00");
        assertThat(foreign.getPlace()).isEqualTo("US");
        CardStatementLine fee = s.getLines().get(1);
        assertThat(fee.getType()).isEqualTo(StatementLineType.FEE);
        assertThat(s.isReconciled()).isTrue();
    }

    @Test
    void should_classify_fee_by_ocr_text_and_installment_by_period_marker() {
        Doc d = base()
                .summary(2, 56, "115/02/10", "0", "1,010", "0", "0", "0", "+1,010")
                .expense(2, 100, "115/01/20", "115/02/05", null, "1,000", "TW")
                .expense(2, 110, "115/02/01", "115/02/05", null, "10", "TW");
        CardStatementParser.SummaryReader ocr = (page, y, a, b) -> y == 100f ? "某某商店 02-06" : "國外交易手續費";

        CardStatement s = parser.parse(d.build(), ocr);

        CardStatementLine inst = s.getLines().get(0);
        assertThat(inst.isInstallment()).isTrue();
        assertThat(inst.getDescription()).isEqualTo("某某商店 02-06");
        assertThat(inst.effectiveDate()).isEqualTo(LocalDate.of(2026, 2, 5));
        assertThat(s.getLines().get(1).getType()).isEqualTo(StatementLineType.FEE);
    }

    @Test
    void should_classify_negative_row_with_last4_as_refund_and_reconcile_against_adjustments() {
        Doc d = base()
                .summary(2, 56, "115/02/10", "0", "1,000", "0", "0", "269", "+731")
                .expense(2, 100, "115/02/01", "115/02/03", null, "1,000", "TW")
                .expense(2, 110, "115/02/02", "115/02/04", null, "-269", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.getLines().get(1).getType()).isEqualTo(StatementLineType.REFUND);
        assertThat(s.isReconciled()).isTrue();
    }

    @Test
    void should_mark_not_reconciled_when_detail_sum_differs_from_summary() {
        Doc d = base()
                .summary(2, 56, "115/01/11", "0", "500", "0", "0", "0", "+500")
                .expense(2, 100, "115/01/02", "115/01/04", null, "100", "TW")
                .expense(2, 110, "115/01/03", "115/01/05", null, "200", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.isReconciled()).isFalse();
        assertThat(s.getProblems()).isNotEmpty();
    }

    @Test
    void should_mark_not_reconciled_when_summary_row_missing() {
        Doc d = base().expense(2, 100, "115/01/02", "115/01/04", null, "100", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.isReconciled()).isFalse();
    }

    @Test
    void should_support_only_ctbc_documents() {
        assertThat(parser.supports(base().build())).isTrue();
        assertThat(parser.supports(new Doc().w(1, 10, 10, "hello").build())).isFalse();
        assertThat(parser.bankCode()).isEqualTo("CTBC");
    }

    @Test
    void should_ignore_rows_that_are_not_detail_lines() {
        Doc d = base()
                .summary(2, 56, "115/01/11", "0", "100", "0", "0", "0", "+100")
                .w(2, 145, 575, "115/01/28").w(2, 222, 575, "90156xx2636x").w(2, 308, 575, "21,539")
                .expense(2, 100, "115/01/02", "115/01/04", null, "100", "TW");

        CardStatement s = parser.parse(d.build(), noOcr);

        assertThat(s.getLines()).hasSize(1);
        assertThat(s.getLines().get(0).getAmount()).isEqualTo(new BigDecimal("100"));
    }
}
