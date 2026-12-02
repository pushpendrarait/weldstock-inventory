package com.weldstock.dto;

public record UserSummaryDto(
        String uid,
        String username,
        String fullName,
        String businessName,
        String role
) {}
