package com.weldstock.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;

public final class SecurityUtils {
    private SecurityUtils() {}

    public static AuthenticatedUser resolveActor(Authentication authentication) {
        if (authentication == null) {
            return new AuthenticatedUser("system", "system", "System", null, "ROLE_OPERATOR");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUser au) {
            return au;
        }
        if (principal instanceof UserDetails ud) {
            String role = ud.getAuthorities().stream()
                    .findFirst()
                    .map(Object::toString)
                    .orElse("ROLE_OPERATOR");
            return new AuthenticatedUser(ud.getUsername(), ud.getUsername(), ud.getUsername(), null, role);
        }
        String name = authentication.getName() != null ? authentication.getName() : "system";
        return new AuthenticatedUser(name, name, name, null, "ROLE_OPERATOR");
    }
}
