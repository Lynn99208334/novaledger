package com.example.novaledger.finance.importjob.statement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.category.service.DefaultCategoryService;
import com.example.novaledger.finance.creditcard.entity.UserCreditCard;
import com.example.novaledger.finance.creditcard.repository.CreditCardRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importjob.dto.UploadJobResponse;
import com.example.novaledger.finance.importjob.entity.UploadFile;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.repository.UploadFileRepository;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.CardStatementLine;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ImportLogRepository;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;

@ExtendWith(MockitoExtension.class)
class CardStatementUploadServiceTest {

    @Mock private CreditCardRepository creditCardRepository;
    @Mock private CardStatementImportService statementImportService;
    @Mock private DefaultCategoryService categoryService;
    @Mock private UploadJobRepository uploadJobRepository;
    @Mock private UploadFileRepository uploadFileRepository;
    @Mock private ParsedRecordRepository parsedRecordRepository;
    @Mock private ImportLogRepository importLogRepository;
    @InjectMocks private CardStatementUploadService service;

    private final MockMultipartFile pdf =
            new MockMultipartFile("file", "12月.pdf", "application/pdf", "%PDF-1.4".getBytes());

    private UserCreditCard card(String last4) {
        UserCreditCard c = new UserCreditCard();
        c.setCardNumberLast4(last4);
        c.setCurrencyCode("TWD");
        return c;
    }

    private CardStatementLine line(StatementLineType type, String last4, String amount, String desc) {
        CardStatementLine l = new CardStatementLine();
        l.setType(type);
        l.setCardLast4(last4);
        l.setAmount(new BigDecimal(amount));
        l.setDescription(desc);
        l.setConsumptionDate(type == StatementLineType.PAYMENT ? null : LocalDate.parse("2026-12-03"));
        l.setPostingDate(LocalDate.parse("2026-12-05"));
        return l;
    }

    private CardStatement statement(boolean reconciled, CardStatementLine... lines) {
        CardStatement s = new CardStatement();
        s.setStatementMonth(YearMonth.of(2026, 12));
        s.setTotalDue(new BigDecimal("500"));
        s.setReconciled(reconciled);
        s.setLines(List.of(lines));
        return s;
    }

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(uploadJobRepository.save(any(UploadJob.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        org.mockito.Mockito.lenient().when(uploadFileRepository.save(any(UploadFile.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void should_reject_when_statement_last4_differs_from_selected_card() {
        when(creditCardRepository.findByIdAndTenantIdAndDeletedAtIsNull(7L, 1L))
                .thenReturn(Optional.of(card("1234")));
        when(statementImportService.readStatement(any())).thenReturn(statement(true,
                line(StatementLineType.EXPENSE, "9999", "100", "店")));

        assertThatThrownBy(() -> service.upload(pdf, 7L, 1L, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_CARD_LAST4_MISMATCH);
        verify(uploadJobRepository, never()).save(any());
    }

    @Test
    void should_ignore_payment_line_without_last4_when_checking_card() {
        when(creditCardRepository.findByIdAndTenantIdAndDeletedAtIsNull(7L, 1L))
                .thenReturn(Optional.of(card("1234")));
        when(statementImportService.readStatement(any())).thenReturn(statement(true,
                line(StatementLineType.EXPENSE, "1234", "100", "店"),
                line(StatementLineType.PAYMENT, null, "-50", "本行扣繳")));
        when(categoryService.assignCategories(anyLong(), anyList())).thenReturn(List.of(3L, 3L));

        UploadJobResponse response = service.upload(pdf, 7L, 1L, 9L);

        assertThat(response.getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void should_save_pending_records_without_dedup_key_when_upload() {
        when(creditCardRepository.findByIdAndTenantIdAndDeletedAtIsNull(7L, 1L))
                .thenReturn(Optional.of(card("1234")));
        when(statementImportService.readStatement(any())).thenReturn(statement(true,
                line(StatementLineType.EXPENSE, "1234", "100", "店")));
        when(categoryService.assignCategories(anyLong(), anyList())).thenReturn(List.of(5L));

        service.upload(pdf, 7L, 1L, 9L);

        ArgumentCaptor<ParsedRecord> rec = ArgumentCaptor.forClass(ParsedRecord.class);
        verify(parsedRecordRepository).save(rec.capture());
        assertThat(rec.getValue().getImportStatus()).isEqualTo(ImportStatus.PENDING);
        assertThat(rec.getValue().getDedupKey()).isNull();
        assertThat(rec.getValue().getCategoryId()).isEqualTo(5L);
        ArgumentCaptor<UploadJob> job = ArgumentCaptor.forClass(UploadJob.class);
        verify(uploadJobRepository, org.mockito.Mockito.atLeastOnce()).save(job.capture());
        assertThat(job.getValue().getCreditCardId()).isEqualTo(7L);
        assertThat(job.getValue().getStatementMonth()).isEqualTo("2026-12");
    }

    @Test
    void should_not_create_records_when_reconcile_fails() {
        when(creditCardRepository.findByIdAndTenantIdAndDeletedAtIsNull(7L, 1L))
                .thenReturn(Optional.of(card("1234")));
        CardStatement s = statement(false, line(StatementLineType.EXPENSE, "1234", "100", "店"));
        s.setProblems(List.of("消費合計與本期帳款不符"));
        when(statementImportService.readStatement(any())).thenReturn(s);

        UploadJobResponse response = service.upload(pdf, 7L, 1L, 9L);

        assertThat(response.getStatus()).isEqualTo("FAILED");
        verify(parsedRecordRepository, never()).save(any());
    }

    @Test
    void should_reject_non_pdf_file() {
        MockMultipartFile xls = new MockMultipartFile("file", "a.xlsx", "application/x", "x".getBytes());

        assertThatThrownBy(() -> service.upload(xls, 7L, 1L, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_PDF_ONLY);
    }
}
