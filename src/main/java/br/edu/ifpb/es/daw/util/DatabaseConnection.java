package br.edu.ifpb.es.daw.util;

import br.edu.ifpb.es.daw.config.AppEnv;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DatabaseConnection {

    private DatabaseConnection() {
        // Classe utilitária — não instanciável
    }

    public static Connection getConnection() throws SQLException {
        String url = AppEnv.get("DB_URL");
        String user = AppEnv.get("DB_USER");
        String password = AppEnv.get("DB_PASSWORD");

        if (url == null || user == null || password == null) {
            throw new IllegalStateException(
                    "Variáveis DB_URL, DB_USER e DB_PASSWORD não encontradas.\n" +
                            "Defina-as no ambiente ou em um arquivo .env na raiz do projeto (use .env.example como template)."
            );
        }

        // Garantir que prepareThreshold=0 esteja presente na URL.
        // Necessário porque o Supabase usa PgBouncer em transaction mode (porta 6543),
        // que não suporta server-side prepared statements do driver JDBC.
        // Sem isso, ocorre erro "prepared statement S_1 already exists".
        if (!url.contains("prepareThreshold=")) {
            url += (url.contains("?") ? "&" : "?") + "prepareThreshold=0";
        }

        return DriverManager.getConnection(url, user, password);
    }
}