package com.smartcampus.demo;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DemoTimetableTest {

    @Test
    void emploiDuTempsSansConflitEtComplet() {
        List<DemoDataLoader.Cours> cours = DemoDataLoader.emploiDuTemps();
        Set<String> vus = new HashSet<>();
        for (DemoDataLoader.Cours c : cours) {
            String moment = "|" + c.jour() + "|" + c.debut();
            assertThat(vus.add("salle:" + c.salle() + moment)).as("salle en double " + c).isTrue();
            assertThat(vus.add("prof:" + c.prof() + moment)).as("enseignant en double " + c).isTrue();
            assertThat(vus.add("groupe:" + c.groupe() + moment)).as("groupe en double " + c).isTrue();
        }
        Map<String, Long> parGroupe = cours.stream()
                .collect(Collectors.groupingBy(DemoDataLoader.Cours::groupe, Collectors.counting()));
        assertThat(parGroupe).hasSize(9);
        assertThat(parGroupe.values()).allMatch(n -> n == 12);
    }
}
