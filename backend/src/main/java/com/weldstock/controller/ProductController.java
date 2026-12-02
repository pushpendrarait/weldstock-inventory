package com.weldstock.controller;

import com.weldstock.dto.ApiResponse;
import com.weldstock.dto.CreateProductRequest;
import com.weldstock.dto.ImageUploadJsonRequest;
import com.weldstock.dto.ProductResponse;
import com.weldstock.dto.UpdateProductRequest;
import com.weldstock.security.AuthenticatedUser;
import com.weldstock.security.SecurityUtils;
import com.weldstock.service.ProductImageService;
import com.weldstock.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private final ProductService productService;
    private final ProductImageService productImageService;

    public ProductController(ProductService productService, ProductImageService productImageService) {
        this.productService = productService;
        this.productImageService = productImageService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ProductResponse>>> listProducts(
            @RequestParam(value = "categoryId", required = false) String categoryId,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "lowStockOnly", required = false) Boolean lowStockOnly,
            @RequestParam(value = "depotId", required = false) String depotId) {
        List<ProductResponse> products = productService.listProducts(categoryId, q, lowStockOnly, depotId);
        return ResponseEntity.ok(ApiResponse.ok("Products retrieved successfully", products));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProductResponse>> getProduct(
            @PathVariable("id") String id,
            @RequestParam(value = "depotId", required = false) String depotId) {
        ProductResponse product = productService.getProduct(id, depotId);
        return ResponseEntity.ok(ApiResponse.ok("Product retrieved successfully", product));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @Valid @RequestBody CreateProductRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        ProductResponse created = productService.createProduct(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Product created successfully", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(
            @PathVariable("id") String id,
            @Valid @RequestBody UpdateProductRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        ProductResponse updated = productService.updateProduct(id, request, actor);
        return ResponseEntity.ok(ApiResponse.ok("Product updated successfully", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteProduct(
            @PathVariable("id") String id,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        Map<String, Object> result = productService.deleteProduct(id, actor);
        return ResponseEntity.ok(ApiResponse.ok("Product deleted successfully", result));
    }

    @RequestMapping(
            value = "/{id}/image",
            method = {RequestMethod.POST, RequestMethod.PUT},
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<ApiResponse<ProductResponse>> uploadProductImageMultipart(
            @PathVariable("id") String id,
            @RequestPart("file") MultipartFile file,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        ProductResponse updated = productImageService.uploadMultipartImage(id, file, actor);
        return ResponseEntity.ok(ApiResponse.ok("Product image uploaded successfully", updated));
    }

    @RequestMapping(
            value = "/{id}/image",
            method = {RequestMethod.POST, RequestMethod.PUT},
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<ProductResponse>> uploadProductImageJson(
            @PathVariable("id") String id,
            @Valid @RequestBody ImageUploadJsonRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        ProductResponse updated = productImageService.uploadJsonImage(id, request, actor);
        return ResponseEntity.ok(ApiResponse.ok("Product image uploaded successfully", updated));
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getProductImage(@PathVariable("id") String id) {
        ProductImageService.StoredImage image = productImageService.getImage(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .contentLength(image.sizeBytes())
                .cacheControl(CacheControl.maxAge(300, TimeUnit.SECONDS).cachePublic())
                .body(image.data());
    }
}
