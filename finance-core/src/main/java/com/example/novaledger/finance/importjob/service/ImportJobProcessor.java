package com.example.novaledger.finance.importjob.service;

import com.example.novaledger.finance.account.entity.UserAccount;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.common.util.SensitiveDataMasker;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.enums.ParseStatus;
import com.example.novaledger.finance.importjob.entity.UploadFile;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.parser.ParseResult;
import com.example.novaledger.finance.importjob.repository.UploadFileRepository;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importrecord.entity.ImportLog;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ImportLogRepository;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** 背景解析匯入檔。獨立成 bean，@Async 才會經過 Spring proxy。 */
@Service
public class ImportJobProcessor {

    private static final Logger log = LoggerFactory.getLogger(ImportJobProcessor.class);

    private final UploadJobRepository uploadJobRepository;
    private final UploadFileRepository uploadFileRepository;
    private final FileParserService fileParserService;
    private final ParsedRecordRepository parsedRecordRepository;
    private final ImportLogRepository importLogRepository;
    private final ImportJobStatusService importJobStatusService;
    private final TransactionTemplate transactionTemplate;
    private final UserAccountRepository userAccountRepository;

    public ImportJobProcessor(UploadJobRepository uploadJobRepository,
                               UploadFileRepository uploadFileRepository,
                               FileParserService fileParserService,
                               ParsedRecordRepository parsedRecordRepository,
                               ImportLogRepository importLogRepository,
                               ImportJobStatusService importJobStatusService,
                               TransactionTemplate transactionTemplate,
                               UserAccountRepository userAccountRepository) {
        this.uploadJobRepository = uploadJobRepository;
        this.uploadFileRepository = uploadFileRepository;
        this.fileParserService = fileParserService;
        this.parsedRecordRepository = parsedRecordRepository;
        this.importLogRepository = importLogRepository;
        this.importJobStatusService = importJobStatusService;
        this.transactionTemplate = transactionTemplate;
        this.userAccountRepository = userAccountRepository;
    }

    @Async
    public void processImportJob(Long jobId, Long tenantId, byte[] fileBytes,
                                 String originalFilename, String mimeType, long fileSize) {
        log.info("action=PROCESS_IMPORT_JOB jobId={} tenantId={} filename={}", jobId, tenantId, originalFilename);
        try {
            transactionTemplate.executeWithoutResult(status -> {
                UploadJob job = uploadJobRepository.findByIdAndTenantId(jobId, tenantId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_JOB_NOT_FOUND));

                job.setStatus("PROCESSING");
                uploadJobRepository.save(job);

                UploadFile uploadFile = new UploadFile();
                uploadFile.setUploadJobId(jobId);
                uploadFile.setTenantId(tenantId);
                uploadFile.setOriginalFilename(originalFilename);
                uploadFile.setStoredFilename("");
                uploadFile.setFileSize(fileSize);
                uploadFile.setMimeType(mimeType);
                uploadFileRepository.save(uploadFile);

                // 帳號驗證：比對檔案內帳號與選定帳戶，不一致時擋下
                if (job.getAccountId() != null) {
                    Optional<String> detectedAccount = fileParserService.extractAccountNumber(
                            fileBytes, originalFilename, job.getParserKey());
                    if (detectedAccount.isPresent()) {
                        UserAccount account = userAccountRepository
                                .findByIdAndTenantIdAndDeletedAtIsNull(job.getAccountId(), tenantId)
                                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_001));
                        String fileAccountNumber = detectedAccount.get().replaceAll("[^0-9]", "");
                        String selectedAccountNumber = account.getAccountNumber() != null
                                ? account.getAccountNumber().replaceAll("[^0-9]", "") : "";
                        if (!fileAccountNumber.isEmpty() && !fileAccountNumber.equals(selectedAccountNumber)) {
                            log.warn("action=ACCOUNT_MISMATCH jobId={} fileAccount={} selectedAccount={}",
                                    jobId, SensitiveDataMasker.maskAccountNumber(fileAccountNumber), SensitiveDataMasker.maskAccountNumber(account.getAccountNumber()));
                            job.setStatus("FAILED");
                            job.setFailReason("ACCOUNT_MISMATCH");
                            job.setFinishedAt(LocalDateTime.now());
                            uploadJobRepository.save(job);
                            ImportLog mismatchLog = new ImportLog();
                            mismatchLog.setTenantId(tenantId);
                            mismatchLog.setUploadJobId(jobId);
                            mismatchLog.setLogLevel("ERROR");
                            mismatchLog.setMessage("帳號不符：檔案帳號（" + SensitiveDataMasker.maskAccountNumber(fileAccountNumber)
                                    + "）與選定帳戶（" + SensitiveDataMasker.maskAccountNumber(account.getAccountNumber()) + "）不符");
                            importLogRepository.save(mismatchLog);
                            return;
                        }
                    } else {
                        log.info("action=ACCOUNT_VERIFY result=SKIPPED reason=NO_ACCOUNT_IN_FILE jobId={} parserKey={} accountId={}",
                                jobId, job.getParserKey(), job.getAccountId());
                    }
                }

                // 格式驗證：檢查 CSV 內容是否符合選定的 parser
                boolean formatOk = fileParserService.canHandle(fileBytes, originalFilename, job.getParserKey());
                if (!formatOk) {
                    log.warn("action=FORMAT_MISMATCH jobId={} parserKey={}", jobId, job.getParserKey());
                    job.setStatus("FAILED");
                    job.setFailReason("FORMAT_MISMATCH");
                    job.setFinishedAt(LocalDateTime.now());
                    uploadJobRepository.save(job);
                    ImportLog fmtLog = new ImportLog();
                    fmtLog.setTenantId(tenantId);
                    fmtLog.setUploadJobId(jobId);
                    fmtLog.setLogLevel("ERROR");
                    fmtLog.setMessage("檔案格式不符：請確認所選銀行與對帳單格式是否正確");
                    importLogRepository.save(fmtLog);
                    return;
                }

                List<ParseResult> results = fileParserService.parse(
                        fileBytes, originalFilename, job.getParserKey());

                // 對帳單沒有幣別欄，以所選帳戶的幣別為準；寫死 TWD 會讓外幣帳戶確認匯入時被擋下
                String currencyCode = job.getAccountId() == null ? "TWD" : userAccountRepository
                        .findByIdAndTenantIdAndDeletedAtIsNull(job.getAccountId(), tenantId)
                        .map(UserAccount::getCurrencyCode)
                        .orElse("TWD");

                int successCount = 0;
                int failCount = 0;
                int dupCount = 0;

                for (ParseResult result : results) {
                    ParsedRecord record = new ParsedRecord();
                    record.setTenantId(tenantId);
                    record.setUploadJobId(jobId);
                    record.setUploadFileId(uploadFile.getId());
                    record.setSourceRowNum(result.getRowNumber());
                    record.setRawData(buildRawDataJson(result));

                    if (result.isSuccess()) {
                        String dedupKey = calculateDedupKey(
                                job.getAccountId(), result);

                        if (parsedRecordRepository.existsByDedupKey(dedupKey)) {
                            record.setParseStatus(ParseStatus.SUCCESS.name());
                            record.setImportStatus(ImportStatus.DUPLICATE);
                            record.setTransactionDate(result.getTransactionDate());
                            record.setDescription(result.getDescription());
                            record.setAmount(result.getAmount());
                            record.setBalance(result.getBalance());
                            record.setCurrencyCode(currencyCode);
                            // dedupKey 不寫入，避免違反 UNIQUE constraint
                            dupCount++;
                            log.debug("action=PARSE_RECORD result=DUPLICATE jobId={} row={} dedupKey={}",
                                    jobId, result.getRowNumber(), dedupKey);
                        } else {
                            record.setParseStatus(ParseStatus.SUCCESS.name());
                            record.setImportStatus(ImportStatus.PENDING);
                            record.setTransactionDate(result.getTransactionDate());
                            record.setDescription(result.getDescription());
                            record.setAmount(result.getAmount());
                            record.setBalance(result.getBalance());
                            record.setCurrencyCode(currencyCode);
                            record.setDedupKey(dedupKey);
                            successCount++;
                        }
                    } else {
                        record.setParseStatus(ParseStatus.FAILED.name());
                        record.setImportStatus(ImportStatus.FAILED);
                        record.setErrorMessage(result.getErrorMessage());
                        failCount++;
                        log.warn("action=PARSE_RECORD result=FAILED jobId={} row={} reason={}",
                                jobId, result.getRowNumber(), result.getErrorMessage());

                        ImportLog importLog = new ImportLog();
                        importLog.setTenantId(tenantId);
                        importLog.setUploadJobId(jobId);
                        importLog.setLogLevel("ERROR");
                        importLog.setMessage(result.getErrorMessage());
                        importLogRepository.save(importLog);
                    }

                    parsedRecordRepository.save(record);
                }

                job.setStatus(failCount == 0 ? "COMPLETED" : "COMPLETED_WITH_ERRORS");
                job.setTotalCount(results.size());
                job.setSuccessCount(successCount);
                job.setFailCount(failCount);
                job.setDupCount(dupCount);
                job.setFinishedAt(LocalDateTime.now());
                uploadJobRepository.save(job);

                log.info("action=PROCESS_IMPORT_JOB result=SUCCESS jobId={} total={} success={} fail={} dup={}",
                        jobId, results.size(), successCount, failCount, dupCount);
            });

        } catch (Exception e) {
            log.error("action=PROCESS_IMPORT_JOB result=FAILED jobId={} reason={}", jobId, e.getMessage(), e);
            importJobStatusService.markJobFailed(jobId, tenantId);
        }
    }

    private String calculateDedupKey(Long accountId, ParseResult result) {
        // SHA-256(accountId + date + amount + balance)
        // balance 為 null 時用空字串，確保信用卡類型仍可去重
        String raw = accountId + "|"
                + result.getTransactionDate() + "|"
                + result.getAmount().toPlainString() + "|"
                + (result.getBalance() != null ? result.getBalance().toPlainString() : "");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 標準，不可能不存在，但必須 catch checked exception
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private String buildRawDataJson(ParseResult result) {
        List<String> raw = result.getRawData();
        if (raw == null || raw.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < raw.size(); i++) {
            sb.append("\"").append(SensitiveDataMasker.maskLongDigits(raw.get(i)).replace("\"", "\\\"")).append("\"");
            if (i < raw.size() - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }
}
