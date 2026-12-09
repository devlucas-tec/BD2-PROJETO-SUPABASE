package br.edu.ifpb.es.daw.dao;

/**
 * Bloqueio otimista (issue #39): a versão informada por quem edita não é mais
 * a atual, porque outra escrita aconteceu depois da leitura. A transação já
 * sofreu rollback quando esta exceção chega ao chamador.
 */
public class ConflitoDeVersaoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final long versaoInformada;
    private final long versaoAtual;

    public ConflitoDeVersaoException(long versaoInformada, long versaoAtual) {
        super("O registro foi alterado por outra operação (versão informada " + versaoInformada
                + ", versão atual " + versaoAtual + "). Recarregue e tente de novo.");
        this.versaoInformada = versaoInformada;
        this.versaoAtual = versaoAtual;
    }

    public long getVersaoInformada() {
        return versaoInformada;
    }

    public long getVersaoAtual() {
        return versaoAtual;
    }
}
