package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class NaoAutenticadoException extends ApiException {

    private static final long serialVersionUID = 1L;

    public NaoAutenticadoException(String mensagem) {
        super(HttpStatus.UNAUTHORIZED, mensagem);
    }
}
