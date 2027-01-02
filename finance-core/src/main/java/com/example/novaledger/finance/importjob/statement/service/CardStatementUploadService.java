package com.example.novaledger.finance.importjob.statement.service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.category.service.DefaultCategoryService;
import com.example.novaledger.finance.creditcard.entity.UserCreditCard;
import com.example.novaledger.finance.creditcard.repository.CreditCardRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.enums.ParseStatus;
import com.example.novaledger.finance.importjob.dto.UploadJobResponse;
import com.example.novaledger.finance.importjob.entity.UploadFile;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.repository.UploadFileRepository;
import com.example.novaledger.finance.importjob.repository.UploadJobRepository;
import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.CardStatementLine;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importrecord.entity.ImportLog;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ImportLogRepository;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;

/**
 * 上傳信用卡 PDF 帳單：讀出明細、核對、存成待確認的解析結果。不保存 PDF。
 * 這裡不寫去重鍵，也不記帳；確認時才由 {@link CardStatementRecordingService} 處理。
 */
@Service
public class CardStatementUploadService {

    public static final String JOB_TYPE = "CARD_STATEMENT";
    private static final Logger log = LoggerFactory.getLogger(CardStatementUploadService.class);
    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;

    private final CreditCardRepository creditCardRepository;
    private final CardStatementImportService statementImportService;
    private final DefaultCategoryService categoryService;
    private final UploadJobRepository uploadJobRepository;
    private final UploadFileRepository uploadFileRepository;
    private final ParsedRecordRepository parsedRecordRepository;
    private final ImportLogRepository importLogRepository;

    public CardStatementUploadService(CreditCardRepository creditCardRepository,
                                      CardStatementImportService statementImportService,
                                      DefaultCategoryService categoryService,
                                      UploadJobRepository uploadJobRepository,
                                      UploadFileRepository uploadFileRepository,
                                      ParsedRecordRepository parsedRecordRepository,
                                      ImportLogRepository importLogRepository) {
        this.creditCardRepository = creditCardRepository;
        this.statementImportService = statementImportService;
        this.categoryService = categoryService;
        this.uploadJobRepository = uploadJobRepository;
        this.uploadFileRepository = uploadFileRepository;
        this.parsedRecordRepository = parsedRecordRepository;
        this.importLogRepository = importLogRepository;
    }

    @Transactional
    public UploadJobResponse upload(MultipartFile file, Long creditCardId, Long tenantId, Long userId) {
        validateFile(file);
        UserCreditCard card = creditCardRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(creditCardId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CARD_001));

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.IMPORT_FILE_READ_FAILED);
        }
        CardStatement statement = statementImportService.readStatement(bytes);
        checkCardLast4(statement, card);

        UploadJob job = new UploadJob();
        job.setTenantId(tenantId);
        job.setCreatedBy(userId);
        job.setJobType(JOB_TYPE);
        job.setParserKey(statement.getBankCode());
        job.setCreditCardId(creditCardId);
        job.setStatementMonth(statement.getStatementMonth() == null
                ? null : statement.getStatementMonth().toString());
        job.setStatementTotal(statement.getTotalDue());
        job.setReconciled(statement.isReconciled());
        job.setStatus("PROCESSING");
        uploadJobRepository.save(job);

        UploadFile uploadFile = new UploadFile();
        uploadFile.setUploadJobId(job.getId());
        uploadFile.setTenantId(tenantId);
        uploadFile.setOriginalFilename(file.getOriginalFilename());
        uploadFile.setStoredFilename("");
        uploadFile.setFileSize(file.getSize());
        uploadFile.setMimeType(file.getContentType());
        uploadFileRepository.save(uploadFile);

        if (!statement.isReconciled()) {
            // 核對不符：不建明細，不自動匯入；原因寫進匯入紀錄給使用者看
            for (String problem : statement.getProblems()) {
                ImportLog importLog = new ImportLog();
                importLog.setTenantId(tenantId);
                importLog.setUploadJobId(job.getId());
                importLog.setLogLevel("ERROR");
                importLog.setMessage(problem);
                importLogRepository.save(importLog);
            }
            job.setStatus("FAILED");
            job.setFailReason("RECONCILE_MISMATCH");
            job.setFinishedAt(LocalDateTime.now());
            uploadJobRepository.save(job);
            log.warn("action=UPLOAD_CARD_STATEMENT result=RECONCILE_MISMATCH jobId={}", job.getId());
            return toResponse(job, file);
        }

        List<CardStatementLine> lines = statement.getLines();
        List<Long> categoryIds = categoryService.assignCategories(tenantId,
                lines.stream().map(CardStatementLine::getDescription).toList());
        int row = 1;
        for (int i = 0; i < lines.size(); i++) {
            parsedRecordRepository.save(toRecord(lines.get(i), categoryIds.get(i), job, uploadFile, row++));
        }
        job.setStatus("COMPLETED");
        job.setTotalCount(lines.size());
        job.setSuccessCount(lines.size());
        job.setFailCount(0);
        job.setDupCount(0);
        job.setFinishedAt(LocalDateTime.now());
        uploadJobRepository.save(job);
        log.info("action=UPLOAD_CARD_STATEMENT result=SUCCESS jobId={} lines={}", job.getId(), lines.size());
        return toResponse(job, file);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.FILE_EMPTY);
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase().endsWith(".pdf")) {
            throw new BusinessException(ErrorCode.IMPORT_PDF_ONLY);
        }
    }

    /** 帳單明細的卡號末四碼必須與所選的卡一致；繳款列沒有末四碼，略過。所選的卡沒填末四碼則不檢查。 */
    private void checkCardLast4(CardStatement statement, UserCreditCard card) {
        String expected = card.getCardNumberLast4();
        if (expected == null || expected.isBlank()) {
            return;
        }
        boolean mismatch = statement.getLines().stream()
                .filter(l -> l.getType() != StatementLineType.PAYMENT)
                .map(CardStatementLine::getCardLast4)
                .anyMatch(last4 -> last4 != null && !last4.equals(expected));
        if (mismatch) {
            throw new BusinessException(ErrorCode.IMPORT_CARD_LAST4_MISMATCH);
        }
    }

    private ParsedRecord toRecord(CardStatementLine line, Long categoryId, UploadJob job,
                                  UploadFile uploadFile, int row) {
        ParsedRecord r = new ParsedRecord();
        r.setTenantId(job.getTenantId());
        r.setUploadJobId(job.getId());
        r.setUploadFileId(uploadFile.getId());
        r.setSourceRowNum(row);
        r.setRawData("[]");
        r.setParseStatus(ParseStatus.SUCCESS.name());
        r.setImportStatus(ImportStatus.PENDING);
        r.setTransactionDate(line.effectiveDate());
        r.setPostingDate(line.getPostingDate());
        r.setDescription(line.getDescription());
        r.setAmount(line.getAmount());
        r.setCurrencyCode("TWD");
        r.setLineType(line.getType().name());
        r.setCategoryId(categoryId);
        r.setCardLast4(line.getCardLast4());
        r.setForeignCurrency(line.getForeignCurrency());
        r.setForeignAmount(line.getForeignAmount());
        return r;
    }

    private UploadJobResponse toResponse(UploadJob job, MultipartFile file) {
        UploadJobResponse response = new UploadJobResponse();
        response.setJobId(job.getId());
        response.setStatus(job.getStatus());
        response.setJobType(job.getJobType());
        response.setOriginalFilename(file.getOriginalFilename());
        response.setCreatedAt(job.getCreatedAt());
        return response;
    }
}
