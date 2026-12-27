package com.smartcampus.equipement;

/** Catégories d'équipements scolaires gérés par SmartCampus. */
public enum CategorieEquipement {
    AUDIOVISUEL("Audiovisuel"),
    MOBILIER("Mobilier"),
    INFORMATIQUE("Informatique"),
    LABORATOIRE("Laboratoire"),
    AUTRE("Autre");

    private final String libelle;

    CategorieEquipement(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}
