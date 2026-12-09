package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class NaoEncontradoException extends ApiException {

    private static final long serialVersionUID = 1L;

    public NaoEncontradoException(String mensagem) {
        super(HttpStatus.NOT_FOUND, mensagem);
    }
}
