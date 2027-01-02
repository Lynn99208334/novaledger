package com.example.novaledger.finance.importjob.statement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.category.service.DefaultCategoryService;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;

@ExtendWith(MockitoExtension.class)
class CardStatementPreviewServiceTest {

    @Mock private ParsedRecordRepository parsedRecordRepository;
    @Mock private DefaultCategoryService categoryService;
    @InjectMocks private CardStatementPreviewService service;

    private ParsedRecord record;

    @BeforeEach
    void setUp() {
        record = new ParsedRecord();
        record.setTenantId(1L);
        record.setUploadJobId(10L);
        record.setImportStatus(ImportStatus.PENDING);
        record.setDescription("OCR 錯字");
        record.setCategoryId(3L);
        org.mockito.Mockito.lenient().when(parsedRecordRepository.findById(5L)).thenReturn(Optional.of(record));
        org.mockito.Mockito.lenient().when(categoryService.ensureDefaultCategories(1L))
                .thenReturn(Map.of("飲食", 3L, "交通", 4L));
    }

    @Test
    void should_update_description_and_category_when_pending() {
        service.updateRecord(10L, 5L, 1L, "正確店名", 4L);

        assertThat(record.getDescription()).isEqualTo("正確店名");
        assertThat(record.getCategoryId()).isEqualTo(4L);
        verify(parsedRecordRepository).save(record);
    }

    @Test
    void should_reject_category_not_in_tenant() {
        assertThatThrownBy(() -> service.updateRecord(10L, 5L, 1L, "店", 999L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_RECORD_INVALID);
        verify(parsedRecordRepository, never()).save(any());
    }

    @Test
    void should_reject_blank_description() {
        assertThatThrownBy(() -> service.updateRecord(10L, 5L, 1L, "  ", 3L))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void should_reject_record_of_other_tenant() {
        assertThatThrownBy(() -> service.updateRecord(10L, 5L, 2L, "店", 3L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_JOB_NOT_FOUND);
    }

    @Test
    void should_reject_record_already_imported() {
        record.setImportStatus(ImportStatus.IMPORTED);

        assertThatThrownBy(() -> service.updateRecord(10L, 5L, 1L, "店", 3L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_RECORD_INVALID);
    }
}
