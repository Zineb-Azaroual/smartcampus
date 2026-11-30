package com.smartcampus.reservation;

import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.UserEntity;
import com.smartcampus.room.Salle;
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

@Entity
@Table(name = "reservations", indexes = {
        @Index(name = "idx_reservation_salle_creneau", columnList = "salle_id,debut,fin"),
        @Index(name = "idx_reservation_statut", columnList = "statut")
})
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "salle_id", nullable = false)
    private Salle salle;

    @ManyToOne(optional = false)
    @JoinColumn(name = "demandeur_id", nullable = false)
    private UserEntity demandeur;

    /** Administrateur qui a validé ou refusé la demande. */
    @ManyToOne
    @JoinColumn(name = "traite_par_id")
    private UserEntity traitePar;

    @Column(nullable = false)
    private LocalDateTime debut;

    @Column(nullable = false)
    private LocalDateTime fin;

    @Column(nullable = false, length = 500)
    private String motif;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TypeReservation type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutReservation statut;

    @Column(length = 500)
    private String raisonRefus;

    @Column(length = 500)
    private String raisonAnnulation;

    /** Groupe d'étudiants concerné par un COURS : il apparaît dans leur emploi du temps. */
    @Column(length = 50)
    private String groupe;

    /** NT-02 : le rappel n'est envoyé qu'une fois. */
    @Column(nullable = false)
    private boolean rappelEnvoye;

    @Column(nullable = false)
    private LocalDateTime creeLe;

    @Version
    private Long version;

    protected Reservation() {
    }

    public Reservation(Salle salle, UserEntity demandeur, LocalDateTime debut, LocalDateTime fin, String motif,
                       TypeReservation type, StatutReservation statut, String groupe, LocalDateTime creeLe) {
        this.salle = salle;
        this.demandeur = demandeur;
        this.debut = debut;
        this.fin = fin;
        this.motif = motif;
        this.type = type;
        this.statut = statut;
        this.groupe = groupe;
        this.creeLe = creeLe;
    }

    public boolean estActive() {
        return statut == StatutReservation.EN_ATTENTE || statut == StatutReservation.CONFIRMEE;
    }

    /** RG9 */
    public void annuler(String raison) {
        if (!estActive()) {
            throw ApiException.conflict("Cette réservation est déjà " + statut.name().toLowerCase().replace('_', ' ') + ".");
        }
        this.statut = StatutReservation.ANNULEE;
        this.raisonAnnulation = raison;
    }

    /** RG5 */
    public void valider(UserEntity admin) {
        exigerEnAttente();
        this.statut = StatutReservation.CONFIRMEE;
        this.traitePar = admin;
    }

    /** RG5 */
    public void refuser(UserEntity admin, String raison) {
        exigerEnAttente();
        this.statut = StatutReservation.REFUSEE;
        this.traitePar = admin;
        this.raisonRefus = raison;
    }

    public void changerSalle(Salle nouvelle) {
        if (!estActive()) {
            throw ApiException.conflict("On ne peut changer la salle que d'une réservation en attente ou confirmée.");
        }
        this.salle = nouvelle;
    }

    /** Réservé au jeu de données de démonstration (DemoDataLoader) : historique déjà traité. */
    public void forcerStatut(StatutReservation statut, UserEntity traitePar, String raison) {
        this.statut = statut;
        this.traitePar = traitePar;
        if (statut == StatutReservation.REFUSEE) {
            this.raisonRefus = raison;
        } else if (statut == StatutReservation.ANNULEE) {
            this.raisonAnnulation = raison;
        }
    }

    public void marquerRappelEnvoye() {
        this.rappelEnvoye = true;
    }

    private void exigerEnAttente() {
        if (statut != StatutReservation.EN_ATTENTE) {
            throw ApiException.conflict("Cette demande a déjà été traitée.");
        }
    }

    public Long getId() {
        return id;
    }

    public Salle getSalle() {
        return salle;
    }

    public UserEntity getDemandeur() {
        return demandeur;
    }

    public UserEntity getTraitePar() {
        return traitePar;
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

    public TypeReservation getType() {
        return type;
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

    public String getGroupe() {
        return groupe;
    }

    public boolean isRappelEnvoye() {
        return rappelEnvoye;
    }

    public LocalDateTime getCreeLe() {
        return creeLe;
    }
}
