package com.smartcampus.auth;

/** RG1 : chaque utilisateur a un seul rôle. */
public enum Role {
    STUDENT("Étudiant"),
    PROFESSOR("Professeur"),
    ADMIN("Administrateur");

    private final String libelle;

    Role(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}
