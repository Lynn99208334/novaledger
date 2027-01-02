package com.example.novaledger.finance.importjob.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.parser.ParseResult;
import com.example.novaledger.finance.importjob.parser.ParserRegistry;
import com.example.novaledger.finance.importjob.repository.UploadFileRepository;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importjob.util.MimeTypeValidator;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ImportLogRepository;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import com.example.novaledger.finance.transaction.service.TransactionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 用真的 Spring proxy 驗證上傳後的背景解析與 log 遮罩。 */
class ImportUploadProcessingTest {

    private static final String FILE_ACCOUNT = "12345678901234";

    @Configuration
    @EnableAsync
    static class AsyncConfig {
    }

    private final UploadJobRepository uploadJobRepository = mock(UploadJobRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final FileParserService fileParserService = mock(FileParserService.class);
    private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
    private final ParsedRecordRepository parsedRecordRepository = mock(ParsedRecordRepository.class);
    private final UserAccount account = new UserAccount();

    private final CompletableFuture<Thread> parsingThread = new CompletableFuture<>();
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger rootLogger = (Logger) LoggerFactory.getLogger("com.example.novaledger");

    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        UploadJob job = new UploadJob();
        job.setTenantId(1L);
        job.setAccountId(1L);
        job.setParserKey("CTBC");
        when(uploadJobRepository.findByIdAndTenantId(any(), any())).thenReturn(Optional.of(job));

        account.setAccountNumber("99999999999999");
        when(userAccountRepository.findByIdAndTenantIdAndDeletedAtIsNull(any(), any()))
                .thenReturn(Optional.of(account));

        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        when(fileParserService.extractAccountNumber(any(), any(), any())).thenAnswer(invocation -> {
            parsingThread.complete(Thread.currentThread());
            return Optional.of(FILE_ACCOUNT);
        });

        appender.start();
        rootLogger.addAppender(appender);

        context = new AnnotationConfigApplicationContext();
        context.register(AsyncConfig.class);
        context.registerBean(UploadJobRepository.class, () -> uploadJobRepository);
        context.registerBean(UserAccountRepository.class, () -> userAccountRepository);
        context.registerBean(com.example.novaledger.finance.importjob.statement.service.CardStatementRecordingService.class,
                () -> mock(com.example.novaledger.finance.importjob.statement.service.CardStatementRecordingService.class));
        context.registerBean(FileParserService.class, () -> fileParserService);
        context.registerBean(TransactionTemplate.class, () -> transactionTemplate);
        context.registerBean(UploadFileRepository.class, () -> mock(UploadFileRepository.class));
        context.registerBean(ParsedRecordRepository.class, () -> parsedRecordRepository);
        context.registerBean(ImportLogRepository.class, () -> mock(ImportLogRepository.class));
        context.registerBean(ParserRegistry.class, () -> mock(ParserRegistry.class));
        context.registerBean(ImportJobStatusService.class, () -> mock(ImportJobStatusService.class));
        context.registerBean(TransactionService.class, () -> mock(TransactionService.class));
        context.registerBean(MimeTypeValidator.class, () -> mock(MimeTypeValidator.class));
        context.registerBean(ImportJobProcessor.class);
        context.registerBean(ImportService.class);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        rootLogger.detachAppender(appender);
        context.close();
    }

    @Test
    void should_parse_on_another_thread_when_upload() throws Exception {
        upload();

        assertThat(parsingThread.get(5, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
    }

    @Test
    void should_mask_file_account_in_log_when_account_mismatch() throws Exception {
        upload();
        parsingThread.get(5, TimeUnit.SECONDS);
        verify(uploadJobRepository, timeout(5000).atLeast(3)).save(any());

        String logs = appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
        assertThat(logs).contains("ACCOUNT_MISMATCH").doesNotContain(FILE_ACCOUNT);
    }

    @Test
    void should_use_account_currency_when_parsing_statement() {
        account.setCurrencyCode("USD");
        doReturn(Optional.empty()).when(fileParserService).extractAccountNumber(any(), any(), any());
        when(fileParserService.canHandle(any(), any(), any())).thenReturn(true);
        when(fileParserService.parse(any(), any(), any())).thenReturn(List.of(ParseResult.success(
                LocalDate.of(2026, 1, 2), "deposit", BigDecimal.TEN, BigDecimal.TEN, 1, List.of())));

        upload();

        ArgumentCaptor<ParsedRecord> saved = ArgumentCaptor.forClass(ParsedRecord.class);
        verify(parsedRecordRepository, timeout(5000)).save(saved.capture());
        assertThat(saved.getValue().getCurrencyCode()).isEqualTo("USD");
    }

    private void upload() {
        MockMultipartFile file = new MockMultipartFile("file", "a.csv", "text/csv", "x".getBytes());
        context.getBean(ImportService.class).createUploadJob(file, "ACCOUNT", "CTBC", 1L, 1L, 10L);
    }
}
