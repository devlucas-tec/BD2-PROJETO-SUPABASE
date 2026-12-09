package br.edu.ifpb.es.daw.dao;

import br.edu.ifpb.es.daw.config.AppEnv;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import br.edu.ifpb.es.daw.util.DatabaseConnection;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #42: com o pool HikariCP as conexões são reaproveitadas, e o contexto
 * de RLS de uma transação não pode aparecer na seguinte.
 */
class PoolContextoIntegrationTest {

    private static final String CONTEXTO = """
            SELECT NULLIF(current_setting('app.usuario_id', true), ''),
                   NULLIF(current_setting('app.usuario_role', true), ''),
                   current_setting('statement_timeout'),
                   pg_backend_pid()
            """;

    record Visto(String usuario, String role, String timeout, int pid) {}

    @BeforeAll
    static void exigirBanco() {
        Assumptions.assumeTrue(AppEnv.get("DB_URL") != null, "Sem DB_URL: teste de integração pulado");
        Assumptions.assumeTrue(AppEnv.getBoolean("DB_POOL", true), "DB_POOL=false: teste do pool pulado");
        try {
            ler();
        } catch (RuntimeException e) {
            Assumptions.abort("Banco inacessível: " + e.getMessage());
        }
    }

    private static Visto ler() {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            try (PreparedStatement st = conn.prepareStatement(CONTEXTO); ResultSet rs = st.executeQuery()) {
                rs.next();
                return new Visto(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4));
            }
        });
    }

    @Test
    @DisplayName("transações anônimas depois de autenticadas não herdam usuário nem papel")
    void semVazamentoEntreTransacoes() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(8);
        try {
            List<Future<Visto>> autenticadas = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                long id = 1000 + i;
                autenticadas.add(threads.submit(() ->
                        JwtAuthenticationFilter.executeAuthenticated(id, "CLIENTE", PoolContextoIntegrationTest::ler)));
            }
            for (int i = 0; i < autenticadas.size(); i++) {
                Visto v = autenticadas.get(i).get();
                assertEquals(String.valueOf(1000 + i), v.usuario());
                assertEquals("CLIENTE", v.role());
            }

            List<Future<Visto>> anonimas = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                anonimas.add(threads.submit(() ->
                        JwtAuthenticationFilter.executeAnonymous(PoolContextoIntegrationTest::ler)));
            }
            java.util.Set<Integer> backends = new java.util.HashSet<>();
            for (Future<Visto> f : anonimas) {
                Visto v = f.get();
                assertNull(v.usuario(), "usuário de outra transação vazou: " + v);
                assertNull(v.role(), "papel de outra transação vazou: " + v);
                backends.add(v.pid());
            }

            HikariDataSource pool = DatabaseConnection.poolAtual();
            assertNotNull(pool, "o pool deveria estar ativo");
            assertTrue(backends.size() <= pool.getMaximumPoolSize(),
                    "400 transações deveriam reaproveitar no máximo " + pool.getMaximumPoolSize()
                            + " conexões, usaram " + backends.size());
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    @DisplayName("statement_timeout de 2 s vale dentro da transação e corta consulta lenta com 57014")
    void tempoLimite() {
        assertEquals("2s", ler().timeout());

        long inicio = System.nanoTime();
        RuntimeException erro = assertThrows(RuntimeException.class, () ->
                TransactionalDataAccess.executeInTransaction(conn -> {
                    try (PreparedStatement st = conn.prepareStatement("SELECT pg_sleep(4)")) {
                        st.execute();
                        return null;
                    }
                }));
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        SQLException sql = (SQLException) erro.getCause();
        assertEquals("57014", sql.getSQLState());
        assertTrue(ms < 3500, "a consulta deveria ser cortada perto de 2 s, levou " + ms + " ms");

        // A conexão volta ao pool saudável: a próxima transação funciona.
        assertEquals("2s", ler().timeout());
    }
}
