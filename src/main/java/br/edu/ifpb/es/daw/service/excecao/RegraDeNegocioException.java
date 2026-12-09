package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class RegraDeNegocioException extends ApiException {

    private static final long serialVersionUID = 1L;

    public RegraDeNegocioException(String mensagem) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, mensagem);
    }
}
