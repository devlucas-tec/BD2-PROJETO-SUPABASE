package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class AcessoNegadoException extends ApiException {

    private static final long serialVersionUID = 1L;

    public AcessoNegadoException(String mensagem) {
        super(HttpStatus.FORBIDDEN, mensagem);
    }
}
