package com.weldstock.config;

import com.weldstock.security.AuthenticatedUser;
import com.weldstock.service.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String ATTR_AUTH_ERROR_CODE = "weldstock.auth.error.code";
    public static final String ATTR_AUTH_ERROR_MSG = "weldstock.auth.error.message";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            if (!token.isEmpty()) {
                try {
                    Claims claims = jwtService.parseToken(token);
                    String uid = claims.getSubject();
                    String username = claims.get("username", String.class);
                    String fullName = claims.get("fullName", String.class);
                    String businessName = claims.get("businessName", String.class);
                    String rawRole = claims.get("role", String.class);

                    if (uid != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                        String normalizedRole = normalizeRole(rawRole);
                        AuthenticatedUser principal = new AuthenticatedUser(
                                uid,
                                username != null ? username : uid,
                                fullName != null ? fullName : "",
                                businessName,
                                normalizedRole
                        );
                        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(normalizedRole));
                        UsernamePasswordAuthenticationToken authToken =
                                new UsernamePasswordAuthenticationToken(principal, null, authorities);
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                    }
                } catch (ExpiredJwtException e) {
                    request.setAttribute(ATTR_AUTH_ERROR_CODE, "TOKEN_EXPIRED");
                    request.setAttribute(ATTR_AUTH_ERROR_MSG, "JWT token has expired. Please sign in again.");
                } catch (Exception e) {
                    request.setAttribute(ATTR_AUTH_ERROR_CODE, "UNAUTHORIZED");
                    request.setAttribute(ATTR_AUTH_ERROR_MSG, "Invalid Bearer JWT token.");
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private static String normalizeRole(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return "ROLE_OPERATOR";
        }
        String upper = rawRole.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
    }
}
