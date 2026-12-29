package com.example.novaledger.integration.finance;

import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importjob.entity.UploadFile;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.repository.UploadFileRepository;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importjob.service.ImportService;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import com.example.novaledger.finance.transaction.entity.Transaction;
import com.example.novaledger.finance.transaction.repository.TransactionRepository;
import com.example.novaledger.finance.transaction.service.TransactionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 併發寫入需要真的資料庫鎖，mock 驗不出來。 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("併發記帳整合測試")
class ConcurrentBookingIntegrationTest {

    @Autowired private TransactionService transactionService;
    @Autowired private ImportService importService;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private UploadJobRepository uploadJobRepository;
    @Autowired private UploadFileRepository uploadFileRepository;
    @Autowired private ParsedRecordRepository parsedRecordRepository;

    @Test
    void should_keep_balance_correct_when_transactions_created_concurrently() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        BigDecimal before = account.getCurrentBalance();

        runConcurrently(10, () -> {
            Transaction tx = new Transaction();
            tx.setTenantId(account.getTenantId());
            tx.setUserId(account.getUserId());
            tx.setAccountId(account.getId());
            tx.setTxTypeCode("INCOME");
            tx.setTransactionDate(LocalDate.now());
            tx.setTotalAmount(BigDecimal.TEN);
            tx.setCurrencyCode("TWD");
            transactionService.createTransaction(tx, List.of());
        });

        BigDecimal after = userAccountRepository.findById(account.getId()).orElseThrow().getCurrentBalance();
        assertThat(after).isEqualByComparingTo(before.add(BigDecimal.valueOf(100)));
    }

    @Test
    void should_import_once_when_confirmed_concurrently() throws Exception {
        UserAccount account = userAccountRepository.findAll().get(0);
        Long tenantId = account.getTenantId();

        UploadJob job = new UploadJob();
        job.setTenantId(tenantId);
        job.setStatus("COMPLETED");
        job.setCreatedBy(account.getUserId());
        job.setJobType("ACCOUNT");
        job.setParserKey("CTBC");
        job.setAccountId(account.getId());
        uploadJobRepository.save(job);

        UploadFile file = new UploadFile();
        file.setUploadJobId(job.getId());
        file.setTenantId(tenantId);
        file.setOriginalFilename("a.csv");
        file.setStoredFilename("");
        file.setFileSize(1L);
        file.setMimeType("text/csv");
        uploadFileRepository.save(file);

        for (int i = 1; i <= 5; i++) {
            ParsedRecord record = new ParsedRecord();
            record.setTenantId(tenantId);
            record.setUploadJobId(job.getId());
            record.setUploadFileId(file.getId());
            record.setSourceRowNum(i);
            record.setRawData("[]");
            record.setParseStatus("SUCCESS");
            record.setImportStatus(ImportStatus.PENDING);
            record.setTransactionDate(LocalDate.now());
            record.setDescription("row" + i);
            record.setAmount(BigDecimal.ONE);
            record.setCurrencyCode("TWD");
            parsedRecordRepository.save(record);
        }
        long before = transactionRepository.count();

        runConcurrently(2, () -> importService.confirmImport(job.getId(), tenantId, account.getUserId()));

        assertThat(transactionRepository.count() - before).isEqualTo(5);
    }

    /** 同時起跑；某一方失敗（例如被鎖擋下）不影響結果判定，由呼叫端檢查資料。 */
    private void runConcurrently(int threads, Runnable task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                task.run();
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
    }
}
