package com.weldstock.controller;

import com.weldstock.dto.ApiResponse;
import com.weldstock.dto.CategoryResponse;
import com.weldstock.dto.CreateCategoryRequest;
import com.weldstock.security.AuthenticatedUser;
import com.weldstock.security.SecurityUtils;
import com.weldstock.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> listCategories(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "depotId", required = false) String depotId) {
        List<CategoryResponse> categories = categoryService.listCategories(q, depotId);
        return ResponseEntity.ok(ApiResponse.ok("Categories retrieved successfully", categories));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody CreateCategoryRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        CategoryResponse created = categoryService.createCategory(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Category created successfully", created));
    }
}
