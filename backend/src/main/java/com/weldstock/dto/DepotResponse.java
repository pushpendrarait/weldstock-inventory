package com.weldstock.dto;

public record DepotResponse(
        String depotId,
        String name,
        String code,
        String location,
        boolean defaultDepot,
        int displayOrder,
        long productCount,
        long totalStock,
        long lowStockCount,
        long createdAt,
        long updatedAt
) {}
