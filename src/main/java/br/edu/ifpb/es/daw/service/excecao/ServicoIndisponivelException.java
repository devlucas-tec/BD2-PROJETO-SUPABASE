package br.edu.ifpb.es.daw.service.excecao;

import org.springframework.http.HttpStatus;

public class ServicoIndisponivelException extends ApiException {

    private static final long serialVersionUID = 1L;

    public ServicoIndisponivelException(String mensagem) {
        super(HttpStatus.SERVICE_UNAVAILABLE, mensagem);
    }
}
