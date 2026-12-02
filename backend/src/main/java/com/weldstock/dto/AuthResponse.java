package com.weldstock.dto;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        UserSummaryDto user
) {
    public AuthResponse(String token, long expiresInSeconds, UserSummaryDto user) {
        this(token, "Bearer", expiresInSeconds, user);
    }
}
