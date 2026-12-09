package br.edu.ifpb.es.daw.util;

import br.edu.ifpb.es.daw.config.AppEnv;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Origem das conexões JDBC.
 *
 * Por padrão usa um pool HikariCP (issue #42): abrir uma conexão nova a cada
 * operação era o maior custo de latência. Com DB_POOL=false volta ao
 * DriverManager, útil para comparar a latência antes e depois.
 *
 * O pool não muda o isolamento do RLS: o TransactionalDataAccess aplica o
 * contexto com set_config(..., true), que morre no fim de cada transação, e
 * as policies usam NULLIF(current_setting(...), '') para o placeholder que
 * sobra no backend reaproveitado.
 *
 * Tempos limite (issue #42), todos configuráveis pelo ambiente:
 * - DB_CONNECT_TIMEOUT_S (2): abrir o socket com o banco;
 * - DB_SOCKET_TIMEOUT_S (5): esperar resposta numa conexão já aberta;
 * - DB_POOL_TIMEOUT_MS (2000): esperar uma conexão livre no pool;
 * - DB_STATEMENT_TIMEOUT_MS (2000): aplicado por transação no TransactionalDataAccess.
 */
public class DatabaseConnection {

    private static volatile HikariDataSource pool;

    private DatabaseConnection() {
        // Classe utilitária — não instanciável
    }

    public static Connection getConnection() throws SQLException {
        if (!AppEnv.getBoolean("DB_POOL", true)) {
            return DriverManager.getConnection(url(), usuario(), senha());
        }
        return pool().getConnection();
    }

    /** Estatísticas do pool para os testes; null quando o pool está desligado ou ainda não foi criado. */
    public static HikariDataSource poolAtual() {
        return pool;
    }

    private static HikariDataSource pool() {
        HikariDataSource atual = pool;
        if (atual == null) {
            synchronized (DatabaseConnection.class) {
                atual = pool;
                if (atual == null) {
                    atual = criarPool();
                    pool = atual;
                }
            }
        }
        return atual;
    }

    private static HikariDataSource criarPool() {
        HikariConfig config = new HikariConfig();
        config.setPoolName("bd2-jdbc");
        config.setJdbcUrl(url());
        config.setUsername(usuario());
        config.setPassword(senha());
        config.setMaximumPoolSize(AppEnv.getInt("DB_POOL_SIZE", 10));
        config.setMinimumIdle(Math.min(2, config.getMaximumPoolSize()));
        config.setConnectionTimeout(AppEnv.getInt("DB_POOL_TIMEOUT_MS", 2000));
        config.setValidationTimeout(1000);
        // O pooler do Supabase derruba conexões ociosas; renovar antes evita erro na primeira consulta.
        config.setMaxLifetime(5 * 60_000L);
        config.setIdleTimeout(60_000L);
        config.setKeepaliveTime(30_000L);
        // Não falhar a subida da aplicação se o banco estiver fora: a vitrine ainda responde do cache.
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    private static String url() {
        String url = AppEnv.get("DB_URL");
        if (url == null || usuario() == null || senha() == null) {
            throw new IllegalStateException(
                    "Variáveis DB_URL, DB_USER e DB_PASSWORD não encontradas.\n" +
                            "Defina-as no ambiente ou em um arquivo .env na raiz do projeto (use .env.example como template)."
            );
        }
        // Garantir que prepareThreshold=0 esteja presente na URL.
        // Necessário porque o Supabase usa PgBouncer em transaction mode (porta 6543),
        // que não suporta server-side prepared statements do driver JDBC.
        // Sem isso, ocorre erro "prepared statement S_1 already exists".
        url = comParametro(url, "prepareThreshold", "0");
        url = comParametro(url, "connectTimeout", String.valueOf(AppEnv.getInt("DB_CONNECT_TIMEOUT_S", 2)));
        url = comParametro(url, "socketTimeout", String.valueOf(AppEnv.getInt("DB_SOCKET_TIMEOUT_S", 5)));
        return url;
    }

    static String comParametro(String url, String nome, String valor) {
        if (url.contains(nome + "=")) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + nome + "=" + valor;
    }

    private static String usuario() {
        return AppEnv.get("DB_USER");
    }

    private static String senha() {
        return AppEnv.get("DB_PASSWORD");
    }
}
