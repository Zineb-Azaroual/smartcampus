package com.smartcampus.reservation;

import com.smartcampus.persistence.UserEntity;
import com.smartcampus.room.Salle;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** NT-05 : « prévenez-moi si cette salle se libère sur ce créneau ». Supprimée une fois envoyée. */
@Entity
@Table(name = "alertes_disponibilite")
public class AlerteDisponibilite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private UserEntity utilisateur;

    @ManyToOne(optional = false)
    @JoinColumn(name = "salle_id", nullable = false)
    private Salle salle;

    @Column(nullable = false)
    private LocalDateTime debut;

    @Column(nullable = false)
    private LocalDateTime fin;

    @Column(nullable = false)
    private LocalDateTime creeLe;

    protected AlerteDisponibilite() {
    }

    public AlerteDisponibilite(UserEntity utilisateur, Salle salle, LocalDateTime debut, LocalDateTime fin,
                               LocalDateTime creeLe) {
        this.utilisateur = utilisateur;
        this.salle = salle;
        this.debut = debut;
        this.fin = fin;
        this.creeLe = creeLe;
    }

    public Long getId() {
        return id;
    }

    public UserEntity getUtilisateur() {
        return utilisateur;
    }

    public Salle getSalle() {
        return salle;
    }

    public LocalDateTime getDebut() {
        return debut;
    }

    public LocalDateTime getFin() {
        return fin;
    }

    public LocalDateTime getCreeLe() {
        return creeLe;
    }
}
