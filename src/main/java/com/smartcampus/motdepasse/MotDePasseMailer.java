package com.smartcampus.motdepasse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Envoi en arrière-plan : la page ne dépend pas du serveur SMTP, et la durée de réponse ne trahit pas un compte. */
@Component
public class MotDePasseMailer {

    private static final Logger log = LoggerFactory.getLogger(MotDePasseMailer.class);

    private final JavaMailSender sender;
    private final String expediteur;
    private final String baseUrl;

    public MotDePasseMailer(JavaMailSender sender,
                            @Value("${smartcampus.mail.expediteur}") String expediteur,
                            @Value("${smartcampus.base-url}") String baseUrl) {
        this.sender = sender;
        this.expediteur = expediteur;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public void envoyerLien(String email, String nom, String jeton, Duration validite) {
        // Le jeton est après « # » : le navigateur ne l'envoie pas au serveur, il n'apparaît donc pas dans les logs.
        envoyer(email, "SmartCampus : réinitialiser votre mot de passe", """
                Bonjour %s,

                Vous avez demandé à changer votre mot de passe SmartCampus.
                Ouvrez ce lien pour en choisir un nouveau :

                %s/mot-de-passe.html#%s

                Ce lien est valable %d minutes et ne sert qu'une fois.
                Si vous n'avez rien demandé, ignorez ce message : votre mot de passe ne change pas.

                SmartCampus, ENSA Khouribga
                """.formatted(nom, baseUrl, jeton, validite.toMinutes()));
    }

    public void confirmerChangement(String email, String nom) {
        envoyer(email, "SmartCampus : votre mot de passe a été modifié", """
                Bonjour %s,

                Le mot de passe de votre compte SmartCampus vient d'être modifié.
                Si ce n'est pas vous, utilisez « Mot de passe oublié » sur la page de connexion
                et prévenez l'administration.

                SmartCampus, ENSA Khouribga
                """.formatted(nom));
    }

    private void envoyer(String destinataire, String sujet, String texte) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(expediteur);
        message.setTo(destinataire);
        message.setSubject(sujet);
        message.setText(texte);
        Thread.startVirtualThread(() -> {
            try {
                sender.send(message);
            } catch (MailException e) {
                log.error("E-mail « {} » non envoyé : vérifiez le serveur SMTP (SC_SMTP_HOST).", sujet, e);
            }
        });
    }
}
