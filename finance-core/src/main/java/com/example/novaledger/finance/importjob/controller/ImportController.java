package com.example.novaledger.finance.importjob.controller;

import com.example.novaledger.common.response.ApiResponse;
import com.example.novaledger.common.tenant.AuthContext;
import com.example.novaledger.finance.importjob.dto.ImportSummary;
import com.example.novaledger.finance.importjob.dto.JobStatusResponse;
import com.example.novaledger.finance.importjob.dto.UploadJobResponse;
import com.example.novaledger.finance.importjob.service.ImportService;
import com.example.novaledger.finance.importjob.statement.service.CardStatementPreviewService;
import com.example.novaledger.finance.importjob.statement.service.CardStatementUploadService;
import com.example.novaledger.finance.importjob.dto.UpdateRecordRequest;
import com.example.novaledger.finance.importrecord.dto.ParsedRecordErrorResponse;
import com.example.novaledger.finance.importrecord.dto.ParsedRecordPreviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Import", description = "Excel 匯入")
@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ImportService importService;
    private final AuthContext authContext;
    private final CardStatementUploadService cardStatementUploadService;
    private final CardStatementPreviewService cardStatementPreviewService;

    public ImportController(ImportService importService, AuthContext authContext,
                            CardStatementUploadService cardStatementUploadService,
                            CardStatementPreviewService cardStatementPreviewService) {
        this.cardStatementPreviewService = cardStatementPreviewService;
        this.importService = importService;
        this.cardStatementUploadService = cardStatementUploadService;
        this.authContext = authContext;
    }

    @Operation(summary = "上傳檔案", description = "支援存摺（ACCOUNT）或信用卡（CREDIT_CARD）格式")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UploadJobResponse>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("jobType") String jobType,
            @RequestParam("bankCode") String bankCode,
            @RequestParam("accountId") Long accountId,
            HttpServletRequest request) {

        Long tenantId = authContext.getCurrentTenantId();
        Long userId = authContext.getCurrentUserId();
        UploadJobResponse response = importService.createUploadJob(
                file, jobType, bankCode, accountId, tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(summary = "上傳信用卡 PDF 帳單", description = "記到指定信用卡；核對不符時 job 狀態為 FAILED")
    @PostMapping(value = "/card-statement", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UploadJobResponse>> uploadCardStatement(
            @RequestParam("file") MultipartFile file,
            @RequestParam("creditCardId") Long creditCardId) {
        Long tenantId = authContext.getCurrentTenantId();
        Long userId = authContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.ok(
                cardStatementUploadService.upload(file, creditCardId, tenantId, userId)));
    }

    @Operation(summary = "預覽時修改信用卡帳單明細的店名與分類")
    @PatchMapping("/jobs/{jobId}/records/{recordId}")
    public ResponseEntity<ApiResponse<Void>> updateRecord(
            @PathVariable Long jobId,
            @PathVariable Long recordId,
            @RequestBody UpdateRecordRequest request) {
        cardStatementPreviewService.updateRecord(jobId, recordId, authContext.getCurrentTenantId(),
                request.getDescription(), request.getCategoryId());
        return ResponseEntity.ok(ApiResponse.ok());
    }

    @Operation(summary = "確認匯入", description = "將 PENDING 的解析記錄寫入交易")
    @PostMapping("/jobs/{jobId}/confirm")
    public ResponseEntity<ApiResponse<ImportSummary>> confirmImport(
            @PathVariable Long jobId,
            HttpServletRequest request) {

        Long tenantId = authContext.getCurrentTenantId();
        Long userId = authContext.getCurrentUserId();
        ImportSummary summary = importService.confirmImport(jobId, tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok(summary));
    }

    @GetMapping("/jobs/{jobId}/status")
    public ResponseEntity<ApiResponse<JobStatusResponse>> getJobStatus(
            @PathVariable Long jobId,
            HttpServletRequest request) {
        Long tenantId = authContext.getCurrentTenantId();
        return ResponseEntity.ok(ApiResponse.ok(importService.getJobStatus(jobId, tenantId)));
    }

    @GetMapping("/jobs/{jobId}/preview")
    public ResponseEntity<ApiResponse<List<ParsedRecordPreviewResponse>>> getJobPreview(
            @PathVariable Long jobId,
            HttpServletRequest request) {
        Long tenantId = authContext.getCurrentTenantId();
        return ResponseEntity.ok(ApiResponse.ok(importService.getJobPreview(jobId, tenantId)));
    }

    @GetMapping("/jobs/{jobId}/errors")
    public ResponseEntity<ApiResponse<List<ParsedRecordErrorResponse>>> getJobErrors(
            @PathVariable Long jobId,
            HttpServletRequest request) {
        Long tenantId = authContext.getCurrentTenantId();
        return ResponseEntity.ok(ApiResponse.ok(importService.getJobErrors(jobId, tenantId)));
    }
}