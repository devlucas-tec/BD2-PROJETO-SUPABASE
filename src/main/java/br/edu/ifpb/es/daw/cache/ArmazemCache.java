package br.edu.ifpb.es.daw.cache;

import java.time.Duration;
import java.util.Optional;

/**
 * Chave-valor usado pelos caches da aplicação (issues #40 e #42).
 *
 * Toda implementação é tolerante a falha: se o armazém cair, ler devolve
 * vazio e gravar/apagar não fazem nada. Quem usa o cache segue pelo banco e
 * nunca recebe exceção daqui.
 */
public interface ArmazemCache {

    Optional<String> ler(String chave);

    void gravar(String chave, String valor, Duration validade);

    void apagar(String... chaves);

    /** false quando não há cache configurado (sem REDIS_URL). */
    boolean ativo();
}
