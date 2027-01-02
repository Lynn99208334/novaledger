package com.example.novaledger.finance.importjob.statement.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.category.service.DefaultCategoryService;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;

/** 預覽時修改待匯入明細的店名與分類（店名是 OCR 結果，可能有錯字）。 */
@Service
public class CardStatementPreviewService {

    private static final int MAX_DESCRIPTION = 500;

    private final ParsedRecordRepository parsedRecordRepository;
    private final DefaultCategoryService categoryService;

    public CardStatementPreviewService(ParsedRecordRepository parsedRecordRepository,
                                       DefaultCategoryService categoryService) {
        this.parsedRecordRepository = parsedRecordRepository;
        this.categoryService = categoryService;
    }

    @Transactional
    public void updateRecord(Long jobId, Long recordId, Long tenantId, String description, Long categoryId) {
        ParsedRecord record = parsedRecordRepository.findById(recordId)
                .filter(r -> r.getTenantId().equals(tenantId) && r.getUploadJobId().equals(jobId))
                .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_JOB_NOT_FOUND));
        if (record.getImportStatus() != ImportStatus.PENDING) {
            throw new BusinessException(ErrorCode.IMPORT_RECORD_INVALID);
        }
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_DESCRIPTION) {
            throw new BusinessException(ErrorCode.IMPORT_RECORD_INVALID);
        }
        if (categoryId != null && !categoryService.ensureDefaultCategories(tenantId).containsValue(categoryId)) {
            throw new BusinessException(ErrorCode.IMPORT_RECORD_INVALID);
        }
        record.setDescription(trimmed);
        record.setCategoryId(categoryId);
        parsedRecordRepository.save(record);
    }
}
