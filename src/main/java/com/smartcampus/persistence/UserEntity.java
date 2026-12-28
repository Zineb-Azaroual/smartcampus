package com.smartcampus.persistence;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private boolean active;

    // Ajouts SC-20 : identité affichée et groupe de l'étudiant (emploi du temps)
    @Column(length = 100)
    private String nom;

    @Column(length = 100)
    private String prenom;

    /** Groupe (classe) d'un étudiant, ex. « INFO-2 ». Null pour les autres rôles. */
    @Column(length = 50)
    private String groupe;

    public UserEntity() {
    }

    public UserEntity(String email, String passwordHash, String role, boolean active) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.active = active;
    }

    // Getters
    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public boolean isActive() {
        return active;
    }

    public String getNom() {
        return nom;
    }

    public String getPrenom() {
        return prenom;
    }

    public String getGroupe() {
        return groupe;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void setIdentite(String prenom, String nom, String groupe) {
        this.prenom = prenom;
        this.nom = nom;
        this.groupe = groupe;
    }

    /** « Prénom Nom », ou l'e-mail si l'identité n'est pas renseignée. */
    public String nomComplet() {
        String full = ((prenom == null ? "" : prenom) + " " + (nom == null ? "" : nom)).trim();
        return full.isEmpty() ? email : full;
    }
}
