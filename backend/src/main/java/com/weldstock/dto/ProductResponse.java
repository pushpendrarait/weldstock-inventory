package com.weldstock.dto;

public record ProductResponse(
        String productId,
        String categoryId,
        String categoryName,
        String name,
        String sku,
        String brand,
        String sizeSpec,
        String unit,
        int stockQuantity,
        int minStockAlert,
        boolean lowStock,
        boolean hasImage,
        String imageUrl,
        boolean active,
        long createdAt,
        long updatedAt
) {}
