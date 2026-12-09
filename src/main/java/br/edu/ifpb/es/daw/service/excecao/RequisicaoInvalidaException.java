package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class RequisicaoInvalidaException extends ApiException {

    private static final long serialVersionUID = 1L;

    public RequisicaoInvalidaException(String mensagem) {
        super(HttpStatus.BAD_REQUEST, mensagem);
    }
}
