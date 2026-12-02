package com.weldstock.dto;

public record TransactionItemResponse(
        String itemId,
        String productId,
        String productName,
        String categoryName,
        String unit,
        int quantity,
        int stockBefore,
        int stockAfter
) {}
