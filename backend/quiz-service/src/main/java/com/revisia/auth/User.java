package com.revisia.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table existante users(id, email, password, full_name, role). Jamais sérialisée telle quelle (mot de passe). */
@Entity
@Table(name = "users")
public class User {

    public static final String ENSEIGNANT = "ENSEIGNANT";
    public static final String ETUDIANT = "ETUDIANT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    /** Hash BCrypt. */
    @Column(nullable = false)
    private String password;

    @Column(name = "full_name")
    private String fullName;

    @Column(nullable = false)
    private String role;

    protected User() {
    }

    public User(String email, String password, String fullName, String role) {
        this.email = email;
        this.password = password;
        this.fullName = fullName;
        this.role = role;
    }

    /**
     * Rôle normalisé ENSEIGNANT / ETUDIANT, quelle que soit la casse ou la variante stockée
     * (ex. "enseignant", "TEACHER", "ROLE_ETUDIANT").
     */
    public String normalizedRole() {
        return normalizeRole(role);
    }

    public static String normalizeRole(String raw) {
        String r = raw == null ? "" : raw.trim().toUpperCase();
        if (r.contains("ENSEIGN") || r.contains("TEACHER") || r.contains("PROF")) {
            return ENSEIGNANT;
        }
        return ETUDIANT;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPassword() {
        return password;
    }

    public String getFullName() {
        return fullName;
    }

    public String getRole() {
        return role;
    }
}
