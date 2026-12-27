package com.smartcampus.equipement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Équipement scolaire réservable par quantité (ex. Data Show, tables, bureaux). */
@Entity
@Table(name = "equipements")
public class Equipement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 120)
    private String nom;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CategorieEquipement categorie;

    @Column(nullable = false)
    private int quantiteTotale;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private boolean actif = true;

    protected Equipement() {
    }

    public Equipement(String code, String nom, CategorieEquipement categorie, int quantiteTotale, String description) {
        modifier(code, nom, categorie, quantiteTotale, description);
        this.actif = true;
    }

    public final void modifier(String code, String nom, CategorieEquipement categorie, int quantiteTotale,
                               String description) {
        this.code = code;
        this.nom = nom;
        this.categorie = categorie;
        this.quantiteTotale = quantiteTotale;
        this.description = description;
    }

    public void setActif(boolean actif) {
        this.actif = actif;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getNom() {
        return nom;
    }

    public CategorieEquipement getCategorie() {
        return categorie;
    }

    public int getQuantiteTotale() {
        return quantiteTotale;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActif() {
        return actif;
    }
}
