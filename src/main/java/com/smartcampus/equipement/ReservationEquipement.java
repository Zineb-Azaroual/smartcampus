package com.smartcampus.equipement;

import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.reservation.StatutReservation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

/** Réservation autonome d'une quantité d'équipement sur un créneau [debut, fin[. */
@Entity
@Table(name = "reservations_equipements", indexes = {
        @Index(name = "idx_resa_equip_creneau", columnList = "equipement_id,debut,fin"),
        @Index(name = "idx_resa_equip_statut", columnList = "statut")
})
public class ReservationEquipement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "equipement_id", nullable = false)
    private Equipement equipement;

    @ManyToOne(optional = false)
    @JoinColumn(name = "demandeur_id", nullable = false)
    private UserEntity demandeur;

    @ManyToOne
    @JoinColumn(name = "traite_par_id")
    private UserEntity traitePar;

    @Column(nullable = false)
    private int quantite;

    @Column(nullable = false)
    private LocalDateTime debut;

    @Column(nullable = false)
    private LocalDateTime fin;

    @Column(nullable = false, length = 500)
    private String motif;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutReservation statut;

    @Column(length = 500)
    private String raisonRefus;

    @Column(length = 500)
    private String raisonAnnulation;

    @Column(nullable = false)
    private LocalDateTime creeLe;

    @Version
    private Long version;

    protected ReservationEquipement() {
    }

    public ReservationEquipement(Equipement equipement, UserEntity demandeur, int quantite,
                                 LocalDateTime debut, LocalDateTime fin, String motif,
                                 StatutReservation statut, LocalDateTime creeLe) {
        this.equipement = equipement;
        this.demandeur = demandeur;
        this.quantite = quantite;
        this.debut = debut;
        this.fin = fin;
        this.motif = motif;
        this.statut = statut;
        this.creeLe = creeLe;
    }

    public boolean estActive() {
        return statut == StatutReservation.EN_ATTENTE || statut == StatutReservation.CONFIRMEE;
    }

    public void annuler(String raison) {
        if (!estActive()) {
            throw ApiException.conflict("Cette réservation d'équipement est déjà "
                    + statut.name().toLowerCase().replace('_', ' ') + ".");
        }
        this.statut = StatutReservation.ANNULEE;
        this.raisonAnnulation = raison;
    }

    public void valider(UserEntity admin) {
        exigerEnAttente();
        this.statut = StatutReservation.CONFIRMEE;
        this.traitePar = admin;
    }

    public void refuser(UserEntity admin, String raison) {
        exigerEnAttente();
        this.statut = StatutReservation.REFUSEE;
        this.traitePar = admin;
        this.raisonRefus = raison;
    }

    private void exigerEnAttente() {
        if (statut != StatutReservation.EN_ATTENTE) {
            throw ApiException.conflict("Cette demande d'équipement a déjà été traitée.");
        }
    }

    public Long getId() {
        return id;
    }

    public Equipement getEquipement() {
        return equipement;
    }

    public UserEntity getDemandeur() {
        return demandeur;
    }

    public UserEntity getTraitePar() {
        return traitePar;
    }

    public int getQuantite() {
        return quantite;
    }

    public LocalDateTime getDebut() {
        return debut;
    }

    public LocalDateTime getFin() {
        return fin;
    }

    public String getMotif() {
        return motif;
    }

    public StatutReservation getStatut() {
        return statut;
    }

    public String getRaisonRefus() {
        return raisonRefus;
    }

    public String getRaisonAnnulation() {
        return raisonAnnulation;
    }

    public LocalDateTime getCreeLe() {
        return creeLe;
    }
}
