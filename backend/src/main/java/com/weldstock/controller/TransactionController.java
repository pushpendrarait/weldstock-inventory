package com.weldstock.controller;

import com.weldstock.dto.ApiResponse;
import com.weldstock.dto.CreateTransactionRequest;
import com.weldstock.dto.TransactionResponse;
import com.weldstock.security.AuthenticatedUser;
import com.weldstock.security.SecurityUtils;
import com.weldstock.service.TransactionService;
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
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<TransactionResponse>> createTransaction(
            @Valid @RequestBody CreateTransactionRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        TransactionResponse committed = transactionService.commitTransaction(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Inventory transaction committed successfully", committed));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<TransactionResponse>>> listTransactions(
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "depotId", required = false) String depotId,
            @RequestParam(value = "limit", required = false, defaultValue = "50") Integer limit) {
        List<TransactionResponse> history = transactionService.listTransactions(type, q, depotId, limit);
        return ResponseEntity.ok(ApiResponse.ok("Transactions retrieved successfully", history));
    }
}
