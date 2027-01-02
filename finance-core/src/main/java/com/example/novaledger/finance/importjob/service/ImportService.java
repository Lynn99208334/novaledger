package com.example.novaledger.finance.importjob.service;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.common.logging.AuditLog;
import com.example.novaledger.common.logging.AuditType;
import com.example.novaledger.finance.account.repository.UserAccountRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importjob.dto.ImportSummary;
import com.example.novaledger.finance.importjob.dto.JobStatusResponse;
import com.example.novaledger.finance.importjob.dto.UploadJobResponse;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.parser.ParserRegistry;
import com.example.novaledger.finance.importjob.util.MimeTypeValidator;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importjob.statement.service.CardStatementRecordingService;
import com.example.novaledger.finance.importrecord.dto.ParsedRecordErrorResponse;
import com.example.novaledger.finance.importrecord.dto.ParsedRecordPreviewResponse;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import com.example.novaledger.finance.transaction.entity.Transaction;
import com.example.novaledger.finance.transaction.entity.TransactionItem;
import com.example.novaledger.finance.transaction.service.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import com.example.novaledger.finance.importjob.util.CardPaymentDetector;
import java.math.BigDecimal;
import java.util.List;

@Service
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;
    private static final List<String> ALLOWED_EXTENSIONS = List.of("xlsx", "xls", "csv");

    private final UploadJobRepository uploadJobRepository;
    private final ParsedRecordRepository parsedRecordRepository;
    private final ParserRegistry parserRegistry;
    private final TransactionService transactionService;
    private final MimeTypeValidator mimeTypeValidator;
    private final ImportJobProcessor importJobProcessor;
    private final UserAccountRepository userAccountRepository;
    private final CardStatementRecordingService cardStatementRecordingService;

    public ImportService(UploadJobRepository uploadJobRepository,
                         ParsedRecordRepository parsedRecordRepository,
                         ParserRegistry parserRegistry,
                         TransactionService transactionService,
                         MimeTypeValidator mimeTypeValidator,
                         ImportJobProcessor importJobProcessor,
                         UserAccountRepository userAccountRepository,
                         CardStatementRecordingService cardStatementRecordingService) {
        this.uploadJobRepository = uploadJobRepository;
        this.parsedRecordRepository = parsedRecordRepository;
        this.parserRegistry = parserRegistry;
        this.transactionService = transactionService;
        this.mimeTypeValidator = mimeTypeValidator;
        this.importJobProcessor = importJobProcessor;
        this.userAccountRepository = userAccountRepository;
        this.cardStatementRecordingService = cardStatementRecordingService;
    }

    // 不加 @Transactional：job 要先 commit，背景執行緒才查得到
    public UploadJobResponse createUploadJob(MultipartFile file, String jobType,
                                             String bankCode, Long accountId,
                                             Long tenantId, Long userId) {
        log.info("action=CREATE_UPLOAD_JOB tenantId={} userId={} filename={} bankCode={}",
                tenantId, userId, file.getOriginalFilename(), bankCode);
        // 帳戶必須屬於目前帳本；否則別人的帳戶 id 會被寫進去重鍵
        userAccountRepository.findByIdAndTenantIdAndDeletedAtIsNull(accountId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_001));
        validateFile(file);

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException e) {
            log.error("action=CREATE_UPLOAD_JOB result=FAILED reason=FILE_READ_FAILED filename={}", file.getOriginalFilename(), e);
            throw new BusinessException(ErrorCode.IMPORT_FILE_READ_FAILED);
        }

        // S10: Tika MIME type 驗證 - 防止改名攻擊
        mimeTypeValidator.validate(fileBytes, file.getOriginalFilename());

        String parserKey = parserRegistry.resolveParserKey(bankCode, file.getOriginalFilename());

        UploadJob job = new UploadJob();
        job.setTenantId(tenantId);
        job.setStatus("PENDING");
        job.setCreatedBy(userId);
        job.setJobType(jobType);
        job.setParserKey(parserKey);
        job.setAccountId(accountId);
        uploadJobRepository.save(job);

        log.info("action=CREATE_UPLOAD_JOB result=SUCCESS jobId={} parserKey={}", job.getId(), parserKey);

        UploadJobResponse response = new UploadJobResponse();
        response.setJobId(job.getId());
        response.setStatus(job.getStatus());
        response.setJobType(job.getJobType());
        response.setOriginalFilename(file.getOriginalFilename());
        response.setCreatedAt(job.getCreatedAt());

        importJobProcessor.processImportJob(job.getId(), tenantId, fileBytes,
                file.getOriginalFilename(), file.getContentType(), file.getSize());

        return response;
    }

    @AuditLog(action = "CONFIRM_IMPORT", type = AuditType.CREATE)
    @Transactional
    public ImportSummary confirmImport(Long jobId, Long tenantId, Long userId) {
        log.info("action=CONFIRM_IMPORT jobId={} tenantId={} userId={}", jobId, tenantId, userId);

        // 鎖住 job：同時的第二次確認要等第一次 commit，之後就查不到 PENDING
        UploadJob job = uploadJobRepository.findWithLockByIdAndTenantId(jobId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_JOB_NOT_FOUND));

        List<ParsedRecord> pendingRecords = parsedRecordRepository
                .findByUploadJobIdAndTenantIdAndImportStatus(jobId, tenantId, ImportStatus.PENDING);

        if (pendingRecords.isEmpty()) {
            log.info("action=CONFIRM_IMPORT result=SKIPPED reason=NO_PENDING_RECORDS jobId={}", jobId);
            return new ImportSummary(jobId, 0, 0);
        }

        if (job.getCreditCardId() != null) {
            CardStatementRecordingService.Result result =
                    cardStatementRecordingService.confirm(job, pendingRecords, tenantId, userId);
            log.info("action=CONFIRM_IMPORT result=SUCCESS jobId={} importedCount={} skippedCount={}",
                    jobId, result.imported(), result.duplicates());
            return new ImportSummary(jobId, result.imported(), result.duplicates());
        }

        int importedCount = 0;
        for (ParsedRecord record : pendingRecords) {
            boolean debit = record.getAmount().compareTo(BigDecimal.ZERO) < 0;
            // 扣信用卡費視為轉帳：帳戶餘額減少，但不算支出（明細由信用卡帳單記），也不帶 creditCardId 避免欠款重複扣
            String txTypeCode = !debit ? "INCOME"
                    : CardPaymentDetector.isCardPayment(record.getDescription()) ? "TRANSFER_OUT" : "EXPENSE";
            BigDecimal totalAmount = record.getAmount().abs();

            Transaction tx = new Transaction();
            tx.setTenantId(tenantId);
            tx.setUserId(userId);
            tx.setAccountId(job.getAccountId());
            tx.setTxTypeCode(txTypeCode);
            tx.setTransactionDate(record.getTransactionDate());
            tx.setTotalAmount(totalAmount);
            tx.setCurrencyCode(record.getCurrencyCode());
            tx.setMemo(record.getDescription());

            TransactionItem item = new TransactionItem();
            item.setAmount(totalAmount);
            item.setMemo(record.getDescription());

            transactionService.createTransaction(tx, List.of(item));

            record.setImportStatus(ImportStatus.IMPORTED);
            parsedRecordRepository.save(record);
            importedCount++;
        }

        int skippedCount = job.getDupCount() != null ? job.getDupCount() : 0;
        log.info("action=CONFIRM_IMPORT result=SUCCESS jobId={} importedCount={} skippedCount={}", jobId, importedCount, skippedCount);
        return new ImportSummary(jobId, importedCount, skippedCount);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.FILE_EMPTY);
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null) {
            throw new BusinessException(ErrorCode.FILE_INVALID);
        }
        String extension = originalFilename
                .substring(originalFilename.lastIndexOf('.') + 1).toLowerCase();
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            log.warn("action=VALIDATE_FILE result=FAILED reason=FILE_TYPE_NOT_SUPPORTED filename={}", originalFilename);
            throw new BusinessException(ErrorCode.FILE_TYPE_NOT_SUPPORTED);
        }
    }

    public JobStatusResponse getJobStatus(Long jobId, Long tenantId) {
        UploadJob job = uploadJobRepository.findById(jobId)
                .filter(j -> j.getTenantId().equals(tenantId))
                .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_JOB_NOT_FOUND));

        return new JobStatusResponse(
                job.getId(),
                job.getStatus(),
                job.getParserKey(),
                job.getTotalCount(),
                job.getSuccessCount(),
                job.getFailCount(),
                job.getFailReason(),
                job.getCreatedAt(),
                job.getFinishedAt()
        );
    }

    public List<ParsedRecordPreviewResponse> getJobPreview(Long jobId, Long tenantId) {
        return parsedRecordRepository
                .findByUploadJobIdAndTenantIdAndParseStatus(jobId, tenantId, "SUCCESS")
                .stream()
                .map(r -> new ParsedRecordPreviewResponse(
                        r.getId(),
                        r.getSourceRowNum(),
                        r.getTransactionDate(),
                        r.getDescription(),
                        r.getAmount(),
                        r.getBalance(),
                        r.getCurrencyCode(),
                        r.getImportStatus().name()
                ).withCardStatement(r.getLineType(), r.getCategoryId(), r.getPostingDate()))
                .toList();
    }

    public List<ParsedRecordErrorResponse> getJobErrors(Long jobId, Long tenantId) {
        return parsedRecordRepository
                .findByUploadJobIdAndTenantIdAndParseStatus(jobId, tenantId, "FAILED")
                .stream()
                .map(r -> new ParsedRecordErrorResponse(
                        r.getId(),
                        r.getSourceRowNum(),
                        r.getRawData(),
                        r.getErrorMessage()
                ))
                .toList();
    }
}
