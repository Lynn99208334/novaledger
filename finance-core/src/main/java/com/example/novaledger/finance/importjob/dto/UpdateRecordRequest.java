package com.example.novaledger.finance.importjob.dto;

import lombok.Data;

@Data
public class UpdateRecordRequest {
    private String description;
    private Long categoryId;
}
