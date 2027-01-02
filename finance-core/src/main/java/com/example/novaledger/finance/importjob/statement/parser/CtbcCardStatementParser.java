package com.example.novaledger.finance.importjob.statement.parser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.CardStatementLine;
import com.example.novaledger.finance.importjob.statement.model.StatementDocument;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importjob.statement.model.StatementWord;

/**
 * 中國信託信用卡帳單。只管中信的版面與規則：
 * <ul>
 *   <li>日期是民國年 115/01/11；明細欄位用 x 座標切（消費日、入帳日、摘要、金額、末四碼、消費地、外幣）。</li>
 *   <li>續頁沒有標題，所以用「列的長相」判斷，不用標題。</li>
 *   <li>中文摘要 PDF 抽不出字，交給 {@link SummaryReader}（OCR）。</li>
 * </ul>
 */
@Component
public class CtbcCardStatementParser implements CardStatementParser {

    private static final Pattern DATE = Pattern.compile("^(\\d{3})/(\\d{2})/(\\d{2})$");
    private static final Pattern NUMBER = Pattern.compile("^[+-]?[\\d,]+$");
    private static final Pattern LAST4 = Pattern.compile("^\\d{4}$");
    private static final Pattern PLACE = Pattern.compile("^[A-Z]{2}$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern FOREIGN_AMOUNT = Pattern.compile("^-?[\\d,]+\\.\\d+$");
    private static final Pattern INSTALLMENT = Pattern.compile("(?<!\\d)\\d{2}-\\d{2}(?!\\d)");

    /** 卡號末四碼欄的位置範圍 */
    private static final float LAST4_MIN_X = 300f;
    private static final float LAST4_MAX_X = 360f;
    /** 消費地、外幣欄的分界 */
    private static final float FOREIGN_MIN_X = 400f;
    /** 消費日欄（靠左）；繳款列只有入帳日，落在比較右邊 */
    private static final float CONSUMPTION_DATE_MAX_X = 40f;
    /** 同一列的 y 誤差 */
    private static final float ROW_TOLERANCE = 1.5f;

    @Override
    public String bankCode() {
        return "CTBC";
    }

    @Override
    public boolean supports(StatementDocument document) {
        return document.words().stream().anyMatch(w -> w.text().toLowerCase().contains("ctbc.tw"));
    }

    @Override
    public CardStatement parse(StatementDocument document, SummaryReader summaryReader) {
        CardStatement statement = new CardStatement();
        statement.setBankCode(bankCode());

        boolean summaryFound = false;
        CardStatementLine previous = null;
        for (List<StatementWord> row : groupRows(document.words())) {
            if (!summaryFound && readSummary(statement, row)) {
                summaryFound = true;
                continue;
            }
            CardStatementLine line = readPayment(row);
            if (line == null) {
                line = readDetail(row, previous, summaryReader, statement);
            }
            if (line != null) {
                statement.getLines().add(line);
                previous = line;
            }
        }

        reconcile(statement, summaryFound);
        return statement;
    }

    // ---------- 列 ----------

    private List<List<StatementWord>> groupRows(List<StatementWord> words) {
        List<StatementWord> sorted = new ArrayList<>(words);
        sorted.sort(Comparator.comparingInt(StatementWord::page).thenComparing(StatementWord::y));
        List<List<StatementWord>> rows = new ArrayList<>();
        List<StatementWord> current = null;
        for (StatementWord w : sorted) {
            if (current == null || current.get(0).page() != w.page()
                    || Math.abs(w.y() - current.get(0).y()) > ROW_TOLERANCE) {
                current = new ArrayList<>();
                rows.add(current);
            }
            current.add(w);
        }
        for (List<StatementWord> r : rows) {
            r.sort(Comparator.comparing(StatementWord::x0));
        }
        return rows;
    }

    /** 帳單上方那一列：結帳日、上期應繳、本期新增、（預借等）、已繳款、調整／退款、本期應繳。 */
    private boolean readSummary(CardStatement s, List<StatementWord> row) {
        if (row.size() != 7 || parseDate(row.get(0).text()) == null) {
            return false;
        }
        for (int i = 1; i < 7; i++) {
            if (!NUMBER.matcher(row.get(i).text()).matches()) {
                return false;
            }
        }
        LocalDate closing = parseDate(row.get(0).text());
        s.setClosingDate(closing);
        s.setStatementMonth(YearMonth.from(closing));
        s.setPreviousBalance(parseAmount(row.get(1).text()));
        s.setNewCharges(parseAmount(row.get(2).text()));
        s.setPaidAmount(parseAmount(row.get(4).text()));
        s.setAdjustments(parseAmount(row.get(5).text()));
        s.setTotalDue(parseAmount(row.get(6).text()));
        return true;
    }

    /** 繳款列：只有一個入帳日與一個負數金額，沒有卡號末四碼。 */
    private CardStatementLine readPayment(List<StatementWord> row) {
        if (row.size() != 2) {
            return null;
        }
        LocalDate date = parseDate(row.get(0).text());
        String amountText = row.get(1).text();
        if (date == null || !amountText.startsWith("-") || !NUMBER.matcher(amountText).matches()) {
            return null;
        }
        CardStatementLine line = new CardStatementLine();
        line.setPostingDate(date);
        line.setAmount(parseAmount(amountText));
        line.setType(StatementLineType.PAYMENT);
        line.setPage(row.get(0).page());
        line.setY(row.get(0).y());
        return line;
    }

    /** 明細列：消費日、入帳日、摘要、金額、末四碼、消費地、外幣。 */
    private CardStatementLine readDetail(List<StatementWord> row, CardStatementLine previous,
                                         SummaryReader summaryReader, CardStatement statement) {
        if (row.size() < 4 || row.get(0).x0() > CONSUMPTION_DATE_MAX_X) {
            return null;
        }
        LocalDate consumption = parseDate(row.get(0).text());
        LocalDate posting = parseDate(row.get(1).text());
        if (consumption == null || posting == null) {
            return null;
        }
        int last4Index = -1;
        for (int i = 2; i < row.size(); i++) {
            StatementWord w = row.get(i);
            if (LAST4.matcher(w.text()).matches() && w.x0() >= LAST4_MIN_X && w.x0() <= LAST4_MAX_X) {
                last4Index = i;
                break;
            }
        }
        if (last4Index < 3 || !NUMBER.matcher(row.get(last4Index - 1).text()).matches()) {
            statement.getProblems().add("第 " + row.get(0).page() + " 頁有一列讀不出金額或卡號，已略過");
            return null;
        }
        StatementWord amountWord = row.get(last4Index - 1);
        StatementWord postingWord = row.get(1);

        CardStatementLine line = new CardStatementLine();
        line.setConsumptionDate(consumption);
        line.setPostingDate(posting);
        line.setAmount(parseAmount(amountWord.text()));
        line.setCardLast4(row.get(last4Index).text());
        line.setPage(row.get(0).page());
        line.setY(row.get(0).y());

        for (int i = last4Index + 1; i < row.size(); i++) {
            StatementWord w = row.get(i);
            if (w.x0() < FOREIGN_MIN_X && PLACE.matcher(w.text()).matches()) {
                line.setPlace(w.text());
            } else if (w.x0() >= FOREIGN_MIN_X && CURRENCY.matcher(w.text()).matches()) {
                line.setForeignCurrency(w.text());
            } else if (w.x0() >= FOREIGN_MIN_X && FOREIGN_AMOUNT.matcher(w.text()).matches()) {
                line.setForeignAmount(parseAmount(w.text()));
            }
        }

        String description = readDescription(row, postingWord, amountWord, summaryReader);
        line.setDescription(description);
        line.setInstallment(INSTALLMENT.matcher(description).find());
        line.setType(classify(line, description, previous));
        return line;
    }

    private String readDescription(List<StatementWord> row, StatementWord postingWord, StatementWord amountWord,
                                   SummaryReader summaryReader) {
        float from = postingWord.x1() + 1;
        float to = amountWord.x0() - 1;
        String text = summaryReader.read(postingWord.page(), postingWord.y(), from, to);
        if (text != null && !text.isBlank()) {
            return text.strip();
        }
        // OCR 沒讀到時，至少留 PDF 抽得出來的英文
        StringBuilder sb = new StringBuilder();
        for (StatementWord w : row) {
            if (w.x0() >= from && w.x1() <= to + 1) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(w.text());
            }
        }
        return sb.toString();
    }

    private StatementLineType classify(CardStatementLine line, String description, CardStatementLine previous) {
        if (description.contains("手續費")) {
            return StatementLineType.FEE;
        }
        if (line.getAmount().signum() < 0) {
            return StatementLineType.REFUND;
        }
        // 國外交易手續費自己一列：緊跟在外幣那列後面、同一天、沒有消費地與外幣
        boolean afterForeignRow = previous != null && previous.getForeignCurrency() != null
                && previous.getType() != StatementLineType.FEE
                && previous.getConsumptionDate().equals(line.getConsumptionDate());
        if (afterForeignRow && line.getPlace() == null && line.getForeignCurrency() == null) {
            return StatementLineType.FEE;
        }
        return StatementLineType.EXPENSE;
    }

    // ---------- 核對 ----------

    /** 消費＋手續費＝本期新增；退款＝調整／退款；繳款＝已繳款。 */
    private void reconcile(CardStatement s, boolean summaryFound) {
        if (!summaryFound) {
            s.getProblems().add("找不到帳單上方的本期帳款資料，無法核對");
            s.setReconciled(false);
            return;
        }
        BigDecimal charges = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
        BigDecimal payments = BigDecimal.ZERO;
        for (CardStatementLine l : s.getLines()) {
            switch (l.getType()) {
                case EXPENSE, FEE -> charges = charges.add(l.getAmount());
                case REFUND -> refunds = refunds.add(l.getAmount().negate());
                case PAYMENT -> payments = payments.add(l.getAmount().negate());
            }
        }
        boolean ok = true;
        if (charges.compareTo(s.getNewCharges()) != 0) {
            s.getProblems().add("消費與手續費合計 " + charges + "，帳單上的本期新增是 " + s.getNewCharges());
            ok = false;
        }
        if (refunds.compareTo(s.getAdjustments()) != 0) {
            s.getProblems().add("退款合計 " + refunds + "，帳單上的調整／退款是 " + s.getAdjustments());
            ok = false;
        }
        if (payments.compareTo(s.getPaidAmount()) != 0) {
            s.getProblems().add("繳款合計 " + payments + "，帳單上的已繳款金額是 " + s.getPaidAmount());
            ok = false;
        }
        s.setReconciled(ok);
    }

    // ---------- 小工具 ----------

    private static LocalDate parseDate(String text) {
        var m = DATE.matcher(text);
        if (!m.matches()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)) + 1911, Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)));
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    private static BigDecimal parseAmount(String text) {
        return new BigDecimal(text.replace(",", "").replace("+", ""));
    }
}
