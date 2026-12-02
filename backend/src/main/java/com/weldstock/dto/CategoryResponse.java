package com.weldstock.dto;

public record CategoryResponse(
        String categoryId,
        String name,
        String description,
        String iconKey,
        String accentColorHex,
        int displayOrder,
        long productCount,
        long totalStock,
        long lowStockCount,
        long createdAt,
        long updatedAt
) {}
