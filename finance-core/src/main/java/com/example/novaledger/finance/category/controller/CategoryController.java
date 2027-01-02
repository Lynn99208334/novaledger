package com.example.novaledger.finance.category.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.novaledger.common.response.ApiResponse;
import com.example.novaledger.common.tenant.AuthContext;
import com.example.novaledger.finance.category.service.DefaultCategoryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Category", description = "分類")
@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    public record CategoryItem(Long id, String name) {}

    private final DefaultCategoryService categoryService;
    private final AuthContext authContext;

    public CategoryController(DefaultCategoryService categoryService, AuthContext authContext) {
        this.categoryService = categoryService;
        this.authContext = authContext;
    }

    @Operation(summary = "列出目前帳本的分類（沒有時先補建預設分類）")
    @GetMapping
    public ResponseEntity<ApiResponse<List<CategoryItem>>> getCategories() {
        List<CategoryItem> items = categoryService.ensureDefaultCategories(authContext.getCurrentTenantId())
                .entrySet().stream()
                .map(e -> new CategoryItem(e.getValue(), e.getKey()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items));
    }
}
