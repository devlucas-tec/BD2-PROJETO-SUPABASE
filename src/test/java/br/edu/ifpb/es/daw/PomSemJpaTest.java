package br.edu.ifpb.es.daw;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** Issues #2, #21 e #37: a camada HTTP não pode trazer JPA nem Hibernate. */
class PomSemJpaTest {

    @Test
    @DisplayName("pom.xml não declara JPA, Hibernate nem spring-data")
    void semJpa() throws Exception {
        // Só as coordenadas contam: comentários podem citar JPA à vontade.
        List<String> coordenadas = Files.readAllLines(Path.of("pom.xml")).stream()
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(l -> l.startsWith("<groupid>") || l.startsWith("<artifactid>"))
                // O artifactId do próprio projeto é um nome herdado, não uma dependência.
                .filter(l -> !l.contains("crud-jpa-template"))
                .toList();
        for (String c : coordenadas) {
            assertFalse(c.contains("jpa"), "JPA no pom: " + c);
            assertFalse(c.contains("hibernate"), "Hibernate no pom: " + c);
            assertFalse(c.contains("persistence"), "jakarta.persistence no pom: " + c);
            assertFalse(c.contains("spring-data") || c.contains("spring-boot-starter-data"), "spring-data no pom: " + c);
        }
    }
}
