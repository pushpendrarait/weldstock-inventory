package com.weldstock.security;

import java.security.Principal;

public record AuthenticatedUser(
        String uid,
        String username,
        String fullName,
        String businessName,
        String role
) implements Principal {

    @Override
    public String getName() {
        return uid;
    }
}
