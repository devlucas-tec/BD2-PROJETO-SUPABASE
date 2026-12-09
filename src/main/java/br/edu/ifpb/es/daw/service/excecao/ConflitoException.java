package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class ConflitoException extends ApiException {

    private static final long serialVersionUID = 1L;

    public ConflitoException(String mensagem) {
        super(HttpStatus.CONFLICT, mensagem);
    }
}
