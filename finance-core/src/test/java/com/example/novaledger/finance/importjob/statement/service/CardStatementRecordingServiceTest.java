package com.example.novaledger.finance.importjob.statement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.novaledger.finance.creditcard.entity.UserCreditCard;
import com.example.novaledger.finance.creditcard.repository.CreditCardRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import com.example.novaledger.finance.transaction.entity.Transaction;
import com.example.novaledger.finance.transaction.entity.TransactionItem;
import com.example.novaledger.finance.transaction.service.TransactionService;

@ExtendWith(MockitoExtension.class)
class CardStatementRecordingServiceTest {

    @Mock private ParsedRecordRepository parsedRecordRepository;
    @Mock private TransactionService transactionService;
    @Mock private CreditCardRepository creditCardRepository;
    @InjectMocks private CardStatementRecordingService service;

    private final Set<String> savedKeys = new HashSet<>();
    private UploadJob job;

    @BeforeEach
    void setUp() {
        job = new UploadJob();
        job.setCreditCardId(7L);
        job.setStatementMonth("2026-12");
        UserCreditCard card = new UserCreditCard();
        card.setCurrencyCode("TWD");
        lenient().when(creditCardRepository.findByIdAndTenantIdAndDeletedAtIsNull(7L, 1L))
                .thenReturn(Optional.of(card));
        lenient().when(parsedRecordRepository.existsByDedupKey(anyString()))
                .thenAnswer(inv -> savedKeys.contains(inv.<String>getArgument(0)));
        lenient().when(parsedRecordRepository.save(any(ParsedRecord.class))).thenAnswer(inv -> {
            ParsedRecord r = inv.getArgument(0);
            if (r.getDedupKey() != null) savedKeys.add(r.getDedupKey());
            return r;
        });
    }

    private ParsedRecord record(String type, String txDate, String postDate, String amount) {
        ParsedRecord r = new ParsedRecord();
        r.setLineType(type);
        r.setTransactionDate(LocalDate.parse(txDate));
        r.setPostingDate(LocalDate.parse(postDate));
        r.setAmount(new BigDecimal(amount));
        r.setDescription("店家");
        r.setCurrencyCode("TWD");
        r.setCategoryId(3L);
        r.setImportStatus(ImportStatus.PENDING);
        return r;
    }

    private List<Transaction> confirm(List<ParsedRecord> records) {
        ArgumentCaptor<Transaction> tx = ArgumentCaptor.forClass(Transaction.class);
        service.confirm(job, records, 1L, 9L);
        verify(transactionService, org.mockito.Mockito.atLeast(0))
                .createTransaction(tx.capture(), any());
        return new ArrayList<>(tx.getAllValues());
    }

    @Test
    void should_record_expense_on_credit_card_with_category_when_confirm() {
        List<Transaction> txs = confirm(List.of(record("EXPENSE", "2026-12-03", "2026-12-05", "120")));

        assertThat(txs).hasSize(1);
        Transaction t = txs.get(0);
        assertThat(t.getCreditCardId()).isEqualTo(7L);
        assertThat(t.getAccountId()).isNull();
        assertThat(t.getTxTypeCode()).isEqualTo("EXPENSE");
        assertThat(t.getTransactionDate()).isEqualTo(LocalDate.parse("2026-12-03"));
        assertThat(t.getTotalAmount()).isEqualByComparingTo("120");
    }

    @Test
    void should_record_payment_as_transfer_in_not_expense_when_confirm() {
        List<Transaction> txs = confirm(List.of(record("PAYMENT", "2026-12-10", "2026-12-10", "-5000")));

        assertThat(txs.get(0).getTxTypeCode()).isEqualTo("TRANSFER_IN");
        assertThat(txs.get(0).getTotalAmount()).isEqualByComparingTo("5000");
    }

    @Test
    void should_record_refund_as_income_when_confirm() {
        List<Transaction> txs = confirm(List.of(record("REFUND", "2026-12-10", "2026-12-12", "-300")));

        assertThat(txs.get(0).getTxTypeCode()).isEqualTo("INCOME");
        assertThat(txs.get(0).getTotalAmount()).isEqualByComparingTo("300");
    }

    @Test
    void should_keep_both_when_same_day_same_shop_same_amount() {
        List<Transaction> txs = confirm(List.of(
                record("EXPENSE", "2026-12-03", "2026-12-05", "60"),
                record("EXPENSE", "2026-12-03", "2026-12-05", "60")));

        assertThat(txs).hasSize(2);
    }

    @Test
    void should_skip_all_when_same_statement_confirmed_again() {
        confirm(List.of(
                record("EXPENSE", "2026-12-03", "2026-12-05", "60"),
                record("EXPENSE", "2026-12-03", "2026-12-05", "60")));

        ParsedRecord again = record("EXPENSE", "2026-12-03", "2026-12-05", "60");
        ParsedRecord again2 = record("EXPENSE", "2026-12-03", "2026-12-05", "60");
        CardStatementRecordingService.Result result = service.confirm(job, List.of(again, again2), 1L, 9L);

        assertThat(result.imported()).isZero();
        assertThat(result.duplicates()).isEqualTo(2);
        assertThat(again.getImportStatus()).isEqualTo(ImportStatus.DUPLICATE);
    }

    @Test
    void should_use_posting_date_as_transaction_date_already_set_on_record() {
        // 分期：parsed record 的 transactionDate 已是入帳日，記帳直接採用
        List<Transaction> txs = confirm(List.of(record("EXPENSE", "2026-12-05", "2026-12-05", "1000")));

        assertThat(txs.get(0).getTransactionDate()).isEqualTo(LocalDate.parse("2026-12-05"));
    }

    @Test
    void should_not_attach_category_to_payment_item() {
        ArgumentCaptor<List<TransactionItem>> items = ArgumentCaptor.forClass(List.class);
        service.confirm(job, List.of(record("PAYMENT", "2026-12-10", "2026-12-10", "-5000")), 1L, 9L);
        verify(transactionService).createTransaction(any(), items.capture());

        assertThat(items.getValue().get(0).getCategoryId()).isNull();
        verify(transactionService, never()).createTransaction(any(), org.mockito.ArgumentMatchers.isNull());
    }
}
