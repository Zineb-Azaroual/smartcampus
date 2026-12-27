package com.smartcampus.motdepasse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcampus.auth.LoginService;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SC-22 : parcours complet, chaque test avec son propre compte. */
@SpringBootTest
@AutoConfigureMockMvc
class MotDePasseFlowTest {

    private static final String ANCIEN = "Ancien-passe-1";
    private static final String NOUVEAU = "Nouveau-passe-2";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired LoginService loginService;
    @Autowired SpringDataUserRepository users;
    @MockitoBean JavaMailSender mail;

    private String email;

    @BeforeEach
    void compte() {
        email = "mdp-" + UUID.randomUUID() + "@smartcampus.ma";
        loginService.register(email, ANCIEN, "STUDENT");
    }

    @Test
    void motDePasseOublieDeBoutEnBout() throws Exception {
        String session = connecter(ANCIEN);
        String jeton = demanderJeton();

        reinitialiser(jeton, NOUVEAU).andExpect(status().isNoContent());

        profil(session).andExpect(status().isUnauthorized());
        assertFalse(loginService.login(email, ANCIEN).isSuccess());
        assertTrue(loginService.login(email, NOUVEAU).isSuccess());
        List<SimpleMailMessage> messages = messages(2);
        assertTrue(messages.get(1).getSubject().contains("modifié"));
        assertFalse(messages.get(1).getText().contains(NOUVEAU));
    }

    @Test
    void leLienNeSertQuUneFois() throws Exception {
        String jeton = demanderJeton();
        reinitialiser(jeton, NOUVEAU).andExpect(status().isNoContent());
        reinitialiser(jeton, "Encore-un-autre-3").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("plus valable")));
        assertTrue(loginService.login(email, NOUVEAU).isSuccess());
    }

    @Test
    void jetonInventeRefuse() throws Exception {
        demanderJeton();
        reinitialiser("nimporte-quoi", NOUVEAU).andExpect(status().isBadRequest());
        assertTrue(loginService.login(email, ANCIEN).isSuccess());
    }

    @Test
    void motDePasseTropCourtRefuseEtLienConserve() throws Exception {
        String jeton = demanderJeton();
        reinitialiser(jeton, "court").andExpect(status().isBadRequest());
        reinitialiser(jeton, NOUVEAU).andExpect(status().isNoContent());
    }

    @Test
    void compteInconnuMemeReponseSansEmail() throws Exception {
        oubli("personne-" + UUID.randomUUID() + "@smartcampus.ma").andExpect(status().isNoContent());
        verify(mail, after(300).never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void compteDesactiveNeRecoitRien() throws Exception {
        UserEntity u = users.findByEmail(email).orElseThrow();
        u.setActive(false);
        users.save(u);
        oubli(email).andExpect(status().isNoContent());
        verify(mail, after(300).never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void compteDesactiveApresLaDemandeNePeutPasReinitialiser() throws Exception {
        String jeton = demanderJeton();
        UserEntity u = users.findByEmail(email).orElseThrow();
        u.setActive(false);
        users.save(u);
        reinitialiser(jeton, NOUVEAU).andExpect(status().isBadRequest());
        assertEquals(u.getPasswordHash(), users.findByEmail(email).orElseThrow().getPasswordHash());
    }

    @Test
    void deuxDemandesRapprocheesUnSeulEmail() throws Exception {
        oubli(email).andExpect(status().isNoContent());
        oubli(email.toUpperCase()).andExpect(status().isNoContent());
        verify(mail, after(300).times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void smtpEnPanneNeBloquePasLaPage() throws Exception {
        doThrow(new MailSendException("panne")).when(mail).send(any(SimpleMailMessage.class));
        oubli(email).andExpect(status().isNoContent());
        verify(mail, timeout(2000)).send(any(SimpleMailMessage.class));
    }

    @Test
    void laReinitialisationDeverrouilleLeCompte() throws Exception {
        for (int i = 0; i < 3; i++) {
            loginService.login(email, "faux-mot-de-passe");
        }
        assertFalse(loginService.login(email, ANCIEN).isSuccess());
        reinitialiser(demanderJeton(), NOUVEAU).andExpect(status().isNoContent());
        assertTrue(loginService.login(email, NOUVEAU).isSuccess());
    }

    @Test
    void changementGardeLaSessionEtFermeLesAutres() throws Exception {
        String ici = connecter(ANCIEN);
        String ailleurs = connecter(ANCIEN);
        changer(ici, ANCIEN, NOUVEAU).andExpect(status().isNoContent());
        profil(ici).andExpect(status().isOk());
        profil(ailleurs).andExpect(status().isUnauthorized());
        assertTrue(loginService.login(email, NOUVEAU).isSuccess());
        assertFalse(loginService.login(email, ANCIEN).isSuccess());
    }

    @Test
    void changementAnnuleUnLienEnAttente() throws Exception {
        String jeton = demanderJeton();
        changer(connecter(ANCIEN), ANCIEN, NOUVEAU).andExpect(status().isNoContent());
        reinitialiser(jeton, "Encore-un-autre-3").andExpect(status().isBadRequest());
    }

    @Test
    void changementRefuse() throws Exception {
        String session = connecter(ANCIEN);
        changer(session, "faux-mot-de-passe", NOUVEAU).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("actuel est incorrect")));
        changer(session, ANCIEN, ANCIEN).andExpect(status().isBadRequest());
        changer(session, ANCIEN, "court").andExpect(status().isBadRequest());
        changer("jeton-invente", ANCIEN, NOUVEAU).andExpect(status().isUnauthorized());
        assertTrue(loginService.login(email, ANCIEN).isSuccess());
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void troisErreursVerrouillentEtFermentLaSession() throws Exception {
        String session = connecter(ANCIEN);
        changer(session, "faux-1-xxxx", NOUVEAU).andExpect(status().isBadRequest());
        changer(session, "faux-2-xxxx", NOUVEAU).andExpect(status().isBadRequest());
        changer(session, "faux-3-xxxx", NOUVEAU).andExpect(status().isLocked());
        profil(session).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ outils

    private String connecter(String motDePasse) {
        return loginService.login(email, motDePasse).token();
    }

    private String demanderJeton() throws Exception {
        oubli(email).andExpect(status().isNoContent());
        SimpleMailMessage m = messages(1).get(0);
        assertEquals(email, m.getTo()[0]);
        Matcher lien = Pattern.compile("http://localhost:8081/mot-de-passe\\.html#(\\S+)").matcher(m.getText());
        assertTrue(lien.find(), m.getText());
        return lien.group(1);
    }

    private List<SimpleMailMessage> messages(int nombre) {
        ArgumentCaptor<SimpleMailMessage> c = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(2000).times(nombre)).send(c.capture());
        return c.getAllValues();
    }

    private ResultActions oubli(String adresse) throws Exception {
        return envoyer("/oubli", null, Map.of("email", adresse));
    }

    private ResultActions reinitialiser(String jeton, String nouveau) throws Exception {
        return envoyer("/reinitialisation", null, Map.of("jeton", jeton, "nouveau", nouveau));
    }

    private ResultActions changer(String session, String actuel, String nouveau) throws Exception {
        return envoyer("/changement", session, Map.of("actuel", actuel, "nouveau", nouveau));
    }

    private ResultActions envoyer(String route, String session, Map<String, String> corps) throws Exception {
        var req = post("/api/mot-de-passe" + route).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(corps));
        return mvc.perform(session == null ? req : req.header("Authorization", "Bearer " + session));
    }

    private ResultActions profil(String session) throws Exception {
        return mvc.perform(get("/api/me").header("Authorization", "Bearer " + session));
    }
}
