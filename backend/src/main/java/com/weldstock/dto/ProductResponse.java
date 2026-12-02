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
        int totalGlobalStock,
        int minStockAlert,
        boolean lowStock,
        boolean hasImage,
        String imageUrl,
        boolean active,
        String depotId,
        String depotName,
        long createdAt,
        long updatedAt
) {}
