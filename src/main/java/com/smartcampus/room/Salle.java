package com.smartcampus.room;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "salles")
public class Salle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TypeSalle type;

    @Column(nullable = false)
    private int capacite;

    /** RG10 : null pour les amphis, qui n'appartiennent à aucun département. */
    @ManyToOne
    @JoinColumn(name = "departement_id")
    private Departement departement;

    protected Salle() {
    }

    public Salle(String code, TypeSalle type, int capacite, Departement departement) {
        modifier(code, type, capacite, departement);
    }

    public final void modifier(String code, TypeSalle type, int capacite, Departement departement) {
        this.code = code;
        this.type = type;
        this.capacite = capacite;
        this.departement = departement;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public TypeSalle getType() {
        return type;
    }

    public int getCapacite() {
        return capacite;
    }

    public Departement getDepartement() {
        return departement;
    }
}
