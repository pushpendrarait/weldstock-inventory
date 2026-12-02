package com.weldstock.dto;

import java.util.List;

public record TransactionResponse(
        String txnId,
        String txnType,
        String billNumber,
        String challanNumber,
        String comment,
        String depotId,
        String depotName,
        int totalItems,
        int totalUnits,
        String createdByUid,
        String createdByUsername,
        long createdAt,
        List<TransactionItemResponse> items
) {}
