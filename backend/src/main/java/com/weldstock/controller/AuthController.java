package com.weldstock.controller;

import com.weldstock.dto.ApiResponse;
import com.weldstock.dto.AuthResponse;
import com.weldstock.dto.LoginRequest;
import com.weldstock.dto.RegisterRequest;
import com.weldstock.dto.UserSummaryDto;
import com.weldstock.security.AuthenticatedUser;
import com.weldstock.security.SecurityUtils;
import com.weldstock.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.ok("Login successful", response));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User registered successfully", response));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserSummaryDto>> me(Authentication authentication) {
        AuthenticatedUser actor = SecurityUtils.resolveActor(authentication);
        UserSummaryDto user = authService.getCurrentUser(actor.uid());
        return ResponseEntity.ok(ApiResponse.ok("Authenticated user profile", user));
    }
}
