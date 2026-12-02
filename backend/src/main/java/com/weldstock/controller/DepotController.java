package com.weldstock.controller;

import com.weldstock.dto.ApiResponse;
import com.weldstock.dto.CreateDepotRequest;
import com.weldstock.dto.DepotResponse;
import com.weldstock.security.AuthenticatedUser;
import com.weldstock.security.SecurityUtils;
import com.weldstock.service.DepotService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/depots")
public class DepotController {

    private final DepotService depotService;

    public DepotController(DepotService depotService) {
        this.depotService = depotService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<DepotResponse>>> listDepots() {
        return ResponseEntity.ok(ApiResponse.ok("Depots retrieved successfully", depotService.listDepots()));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<DepotResponse>> createDepot(
            @Valid @RequestBody CreateDepotRequest request,
            Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        DepotResponse created = depotService.createDepot(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Depot created successfully", created));
    }
}
