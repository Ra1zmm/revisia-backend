package com.revisia.auth;

import org.springframework.security.core.context.SecurityContextHolder;

import com.revisia.common.ApiException;

/** Authenticated user taken from the JWT (no database access per request). */
public record AuthUser(Long id, String email, String role) {

    public boolean isTeacher() {
        return User.ENSEIGNANT.equals(role);
    }

    public boolean isStudent() {
        return User.ETUDIANT.equals(role);
    }

    /** Current user; 401 if the request is not authenticated. */
    public static AuthUser current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser user) {
            return user;
        }
        throw new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Authentication required");
    }
}
