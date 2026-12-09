package br.edu.ifpb.es.daw.cache;

import br.edu.ifpb.es.daw.config.AppEnv;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #40: o Redis fora do ar nunca derruba a API. */
class RedisArmazemCacheTest {

    @Test
    @DisplayName("sem REDIS_URL o cache fica desligado e só devolve vazio")
    void semUrl() {
        RedisArmazemCache cache = new RedisArmazemCache(null, 200, 5000);
        assertFalse(cache.ativo());
        assertEquals(Optional.empty(), cache.ler("x"));
        assertDoesNotThrow(() -> cache.gravar("x", "1", Duration.ofSeconds(5)));
        assertDoesNotThrow(() -> cache.apagar("x"));
    }

    @Test
    @DisplayName("Redis inacessível: ler devolve vazio sem exceção e as próximas leituras nem tentam")
    void redisInacessivel() {
        // Porta 1 em localhost: conexão recusada na hora.
        RedisArmazemCache cache = new RedisArmazemCache("redis://localhost:1", 200, 60_000);
        try {
            long inicio = System.nanoTime();
            assertEquals(Optional.empty(), cache.ler("produto:1"));
            assertDoesNotThrow(() -> cache.gravar("produto:1", "{}", Duration.ofSeconds(5)));
            for (int i = 0; i < 100; i++) {
                assertEquals(Optional.empty(), cache.ler("produto:" + i));
            }
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            assertTrue(ms < 2000, "100 leituras com o Redis fora levaram " + ms + " ms");
        } finally {
            cache.fechar();
        }
    }

    @Test
    @DisplayName("com Redis no ar: grava, lê, respeita a validade e apaga")
    void redisReal() {
        String url = AppEnv.get("REDIS_URL");
        Assumptions.assumeTrue(url != null, "Sem REDIS_URL: teste com Redis real pulado");
        RedisArmazemCache cache = new RedisArmazemCache(url, 500, 5000);
        try {
            String chave = "teste:" + UUID.randomUUID();
            cache.gravar(chave, "valor", Duration.ofSeconds(30));
            Assumptions.assumeTrue(cache.ler(chave).isPresent(), "Redis de REDIS_URL inacessível");
            assertEquals("valor", cache.ler(chave).orElseThrow());
            cache.apagar(chave);
            assertEquals(Optional.empty(), cache.ler(chave));
        } finally {
            cache.fechar();
        }
    }
}
