package br.edu.ifpb.es.daw.config;

import io.github.cdimascio.dotenv.Dotenv;

/**
 * Leitura centralizada da configuração.
 *
 * Procura primeiro nas variáveis de ambiente do processo e, se não achar,
 * no arquivo .env da raiz. Assim o mesmo código roda na máquina de quem
 * desenvolve (com .env) e em um servidor (só com variáveis de ambiente).
 * O .env é opcional: sem ele, nada quebra na carga da classe.
 */
public final class AppEnv {

    private static final Dotenv DOTENV = Dotenv.configure().ignoreIfMissing().load();

    private AppEnv() {
    }

    /** Valor da variável, ou null se ausente ou em branco. */
    public static String get(String nome) {
        String valor = System.getenv(nome);
        if (valor == null || valor.isBlank()) {
            valor = DOTENV.get(nome);
        }
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    public static String get(String nome, String padrao) {
        String valor = get(nome);
        return valor != null ? valor : padrao;
    }

    public static int getInt(String nome, int padrao) {
        String valor = get(nome);
        if (valor == null) {
            return padrao;
        }
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Valor inválido para " + nome + ": " + valor, e);
        }
    }

    public static boolean getBoolean(String nome, boolean padrao) {
        String valor = get(nome);
        return valor == null ? padrao : Boolean.parseBoolean(valor);
    }
}
