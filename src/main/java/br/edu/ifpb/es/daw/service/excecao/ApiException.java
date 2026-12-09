package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

/** Erro de negócio que já sabe qual status HTTP representa. */
public abstract class ApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String mensagem) {
        super(mensagem);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
