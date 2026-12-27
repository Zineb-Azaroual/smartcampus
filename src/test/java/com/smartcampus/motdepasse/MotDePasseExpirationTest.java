package com.smartcampus.motdepasse;

import com.smartcampus.auth.LoginService;
import com.smartcampus.auth.PasswordHasher;
import com.smartcampus.common.ApiException;
import com.smartcampus.persistence.SpringDataUserRepository;
import com.smartcampus.persistence.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MotDePasseExpirationTest {

    private static final Instant DEPART = Instant.parse("2026-12-27T10:00:00Z");

    private final SpringDataUserRepository users = mock(SpringDataUserRepository.class);
    private final MotDePasseMailer mailer = mock(MotDePasseMailer.class);
    private final Clock clock = mock(Clock.class);
    private final MotDePasseService service = new MotDePasseService(users, mock(LoginService.class),
            new PasswordHasher(1000), mailer, clock);

    @BeforeEach
    void preparer() {
        UserEntity u = mock(UserEntity.class);
        when(u.getId()).thenReturn(7L);
        when(u.getEmail()).thenReturn("a@smartcampus.ma");
        when(u.nomComplet()).thenReturn("A");
        when(u.isActive()).thenReturn(true);
        when(users.findByEmail("a@smartcampus.ma")).thenReturn(Optional.of(u));
        when(users.findById(7L)).thenReturn(Optional.of(u));
    }

    @Test
    void valableJusteAvantTrenteMinutes() {
        String jeton = demander(DEPART);
        when(clock.instant()).thenReturn(DEPART.plus(Duration.ofMinutes(30)).minusSeconds(1));
        assertDoesNotThrow(() -> service.reinitialiser(jeton, "Nouveau-passe-2"));
    }

    @Test
    void expireApresTrenteMinutes() {
        String jeton = demander(DEPART);
        when(clock.instant()).thenReturn(DEPART.plus(Duration.ofMinutes(30)));
        assertThrows(ApiException.class, () -> service.reinitialiser(jeton, "Nouveau-passe-2"));
    }

    @Test
    void uneNouvelleDemandeAnnuleLAncienLien() {
        String premier = demander(DEPART);
        String second = demander(DEPART.plusSeconds(61));
        assertThrows(ApiException.class, () -> service.reinitialiser(premier, "Nouveau-passe-2"));
        assertDoesNotThrow(() -> service.reinitialiser(second, "Nouveau-passe-2"));
    }

    private String demander(Instant quand) {
        when(clock.instant()).thenReturn(quand);
        service.demanderLien("a@smartcampus.ma");
        ArgumentCaptor<String> jeton = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce()).envoyerLien(any(), any(), jeton.capture(), any());
        return jeton.getValue();
    }
}
