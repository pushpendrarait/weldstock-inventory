package com.weldstock.service;

import com.weldstock.dto.AuthResponse;
import com.weldstock.dto.LoginRequest;
import com.weldstock.dto.RegisterRequest;
import com.weldstock.dto.UserSummaryDto;
import com.weldstock.entity.WeldUser;
import com.weldstock.exception.DuplicateResourceException;
import com.weldstock.exception.InvalidCredentialsException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    private final WeldUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditLogService auditLogService;

    public AuthService(WeldUserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String username = request.getUsername() != null ? request.getUsername().trim() : "";
        String password = request.getPassword() != null ? request.getPassword() : "";

        WeldUser user = userRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new InvalidCredentialsException("Invalid username or password"));

        if (!user.isActive()) {
            throw new InvalidCredentialsException("User account is inactive");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid username or password");
        }

        String token = jwtService.generateToken(user);
        auditLogService.record(
                "USER_LOGIN",
                user.getUid(),
                user.getUsername(),
                "USER",
                user.getUid(),
                Map.of("role", user.getRole())
        );

        return new AuthResponse(token, jwtService.getExpirationSeconds(), toSummary(user));
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedUsername = request.getUsername().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new DuplicateResourceException("DUPLICATE_USERNAME",
                    "Username '" + request.getUsername().trim() + "' is already taken");
        }

        long now = System.currentTimeMillis();
        String businessName = request.getBusinessName() != null && !request.getBusinessName().trim().isEmpty()
                ? request.getBusinessName().trim()
                : "WeldStock Industrial Depot";

        WeldUser user = new WeldUser();
        user.setUid("usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        user.setUsername(normalizedUsername);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setFullName(request.getFullName().trim());
        user.setBusinessName(businessName);
        user.setRole("ROLE_OPERATOR");
        user.setActive(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        userRepository.saveAndFlush(user);

        String token = jwtService.generateToken(user);
        auditLogService.record(
                "USER_REGISTERED",
                user.getUid(),
                user.getUsername(),
                "USER",
                user.getUid(),
                Map.of("role", user.getRole(), "businessName", businessName)
        );

        return new AuthResponse(token, jwtService.getExpirationSeconds(), toSummary(user));
    }

    @Transactional(readOnly = true)
    public UserSummaryDto getCurrentUser(String uid) {
        WeldUser user = userRepository.findById(uid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!user.isActive()) {
            throw new InvalidCredentialsException("User account is inactive");
        }
        return toSummary(user);
    }

    public static UserSummaryDto toSummary(WeldUser user) {
        return new UserSummaryDto(
                user.getUid(),
                user.getUsername(),
                user.getFullName(),
                user.getBusinessName(),
                user.getRole()
        );
    }
}
