package com.weldstock.service;

import com.weldstock.dto.ImageUploadJsonRequest;
import com.weldstock.dto.ProductResponse;
import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.PayloadTooLargeException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.exception.UnsupportedImageMediaTypeException;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldProductRepository;
import com.weldstock.security.AuthenticatedUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Handles binary BYTEA product image persistence exclusively via JdbcTemplate (ps.setBytes / rs.getBytes)
 * to ensure 100% compatibility across Neon PostgreSQL and H2 PostgreSQL-Mode without Hibernate @Lob OID issues.
 */
@Service
public class ProductImageService {

    public static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024; // 2 MB

    private final JdbcTemplate jdbcTemplate;
    private final WeldProductRepository productRepository;
    private final WeldCategoryRepository categoryRepository;
    private final AuditLogService auditLogService;

    public record ValidatedImage(String contentType, byte[] bytes) {}

    public record StoredImage(String productId, String contentType, byte[] data, int sizeBytes, long updatedAt) {}

    public ProductImageService(JdbcTemplate jdbcTemplate,
                               WeldProductRepository productRepository,
                               WeldCategoryRepository categoryRepository,
                               AuditLogService auditLogService) {
        this.jdbcTemplate = jdbcTemplate;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public ProductResponse uploadMultipartImage(String productId, MultipartFile file, AuthenticatedUser actor) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Image file must not be empty");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to read uploaded image bytes", e);
        }
        ValidatedImage validated = validateBytesAndType(bytes, file.getContentType());
        return saveImageAndUpdateProduct(productId, validated, actor);
    }

    @Transactional
    public ProductResponse uploadJsonImage(String productId, ImageUploadJsonRequest request, AuthenticatedUser actor) {
        ValidatedImage validated = decodeAndValidateBase64(request.getImageBase64(), request.getContentType());
        return saveImageAndUpdateProduct(productId, validated, actor);
    }

    public ValidatedImage decodeAndValidateBase64(String rawBase64, String declaredContentType) {
        if (rawBase64 == null || rawBase64.trim().isEmpty()) {
            throw new IllegalArgumentException("imageBase64 must not be blank");
        }
        String cleaned = rawBase64.trim();
        String extractedMime = declaredContentType;

        if (cleaned.startsWith("data:")) {
            int commaIdx = cleaned.indexOf(',');
            if (commaIdx < 0) {
                throw new IllegalArgumentException("Malformed data URI for imageBase64");
            }
            String header = cleaned.substring(5, commaIdx);
            String[] parts = header.split(";");
            if (parts.length > 0 && !parts[0].isBlank() && (extractedMime == null || extractedMime.isBlank())) {
                extractedMime = parts[0].trim();
            }
            cleaned = cleaned.substring(commaIdx + 1).trim();
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(cleaned.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid Base64 image payload");
        }
        return validateBytesAndType(decoded, extractedMime);
    }

    public ValidatedImage validateBytesAndType(byte[] bytes, String declaredContentType) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Image payload must not be empty");
        }
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw new PayloadTooLargeException(
                    "Image size (" + bytes.length + " bytes) exceeds maximum allowed 2 MB (" + MAX_IMAGE_BYTES + " bytes)");
        }

        String normalized = normalizeImageContentType(declaredContentType, bytes);
        if (normalized == null || !normalized.startsWith("image/")) {
            throw new UnsupportedImageMediaTypeException(
                    "Unsupported media type '" + declaredContentType + "'. Allowed types: image/jpeg, image/png, image/webp, image/*");
        }
        return new ValidatedImage(normalized, bytes);
    }

    private ProductResponse saveImageAndUpdateProduct(String productId, ValidatedImage image, AuthenticatedUser actor) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));

        long now = System.currentTimeMillis();
        upsertImageBytes(product.getProductId(), image.contentType(), image.bytes(), now);

        product.setHasImage(true);
        product.setUpdatedAt(now);
        WeldProduct saved = productRepository.saveAndFlush(product);

        auditLogService.record(
                "IMAGE_UPLOADED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "PRODUCT",
                saved.getProductId(),
                Map.of("contentType", image.contentType(), "sizeBytes", image.bytes().length)
        );

        String categoryName = categoryRepository.findById(saved.getCategoryId())
                .map(WeldCategory::getName)
                .orElse(null);

        return ProductService.toResponse(saved, categoryName);
    }

    public void upsertImageBytes(String productId, String contentType, byte[] bytes, long updatedAt) {
        int updated = jdbcTemplate.update(
                "UPDATE weld_product_images SET content_type = ?, image_data = ?, size_bytes = ?, updated_at = ? WHERE product_id = ?",
                ps -> {
                    ps.setString(1, contentType);
                    ps.setBytes(2, bytes);
                    ps.setInt(3, bytes.length);
                    ps.setLong(4, updatedAt);
                    ps.setString(5, productId);
                }
        );

        if (updated == 0) {
            jdbcTemplate.update(
                    "INSERT INTO weld_product_images (product_id, content_type, image_data, size_bytes, updated_at) VALUES (?, ?, ?, ?, ?)",
                    ps -> {
                        ps.setString(1, productId);
                        ps.setString(2, contentType);
                        ps.setBytes(3, bytes);
                        ps.setInt(4, bytes.length);
                        ps.setLong(5, updatedAt);
                    }
            );
        }
    }

    public void deleteImageBytes(String productId) {
        jdbcTemplate.update("DELETE FROM weld_product_images WHERE product_id = ?", productId);
    }

    @Transactional(readOnly = true)
    public StoredImage getImage(String productId) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));

        List<StoredImage> rows = jdbcTemplate.query(
                "SELECT product_id, content_type, image_data, size_bytes, updated_at FROM weld_product_images WHERE product_id = ?",
                ps -> ps.setString(1, product.getProductId()),
                (rs, rowNum) -> new StoredImage(
                        rs.getString("product_id"),
                        rs.getString("content_type"),
                        rs.getBytes("image_data"),
                        rs.getInt("size_bytes"),
                        rs.getLong("updated_at")
                )
        );

        if (rows.isEmpty() || rows.get(0).data() == null || rows.get(0).data().length == 0) {
            throw new ResourceNotFoundException("Image not found for product: " + productId);
        }
        return rows.get(0);
    }

    private static String normalizeImageContentType(String declared, byte[] bytes) {
        if (declared != null && !declared.isBlank()) {
            String lower = declared.trim().toLowerCase(Locale.ROOT);
            int semi = lower.indexOf(';');
            if (semi >= 0) {
                lower = lower.substring(0, semi).trim();
            }
            if ("image/jpg".equals(lower)) {
                return "image/jpeg";
            }
            if (lower.startsWith("image/")) {
                return lower;
            }
            if (!"application/octet-stream".equals(lower)) {
                return lower; // Will be rejected as unsupported media type (e.g. text/plain, application/pdf)
            }
        }
        return sniffMagicContentType(bytes);
    }

    private static String sniffMagicContentType(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') {
            return "image/gif";
        }
        return null;
    }
}
