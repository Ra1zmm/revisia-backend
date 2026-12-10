package com.revisia.auth;

import org.springframework.security.core.context.SecurityContextHolder;

import com.revisia.common.ApiException;

/** Utilisateur authentifié extrait du JWT (aucun accès base à chaque requête). */
public record AuthUser(Long id, String email, String role) {

    public boolean isTeacher() {
        return User.ENSEIGNANT.equals(role);
    }

    public boolean isStudent() {
        return User.ETUDIANT.equals(role);
    }

    /** Utilisateur courant ; 401 si la requête n'est pas authentifiée. */
    public static AuthUser current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser user) {
            return user;
        }
        throw new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Authentification requise");
    }
}
