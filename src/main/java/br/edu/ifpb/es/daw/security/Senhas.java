package br.edu.ifpb.es.daw.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Hash de senha com BCrypt (custo 10).
 *
 * O hash de referência serve para gastar o mesmo tempo quando o e-mail não
 * existe: assim o login não revela, pelo tempo de resposta, se a conta existe.
 */
public final class Senhas {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(10);
    private static final String HASH_DE_REFERENCIA = ENCODER.encode("senha-que-nao-pertence-a-ninguem");

    private Senhas() {
    }

    public static String hash(String senha) {
        return ENCODER.encode(senha);
    }

    public static boolean confere(String senha, String hash) {
        if (senha == null || hash == null || !hash.startsWith("$2")) {
            ENCODER.matches(senha == null ? "" : senha, HASH_DE_REFERENCIA);
            return false;
        }
        return ENCODER.matches(senha, hash);
    }

    /** Compara com um hash fixo só para igualar o tempo de resposta. */
    public static void gastarTempoEquivalente(String senha) {
        ENCODER.matches(senha == null ? "" : senha, HASH_DE_REFERENCIA);
    }
}
