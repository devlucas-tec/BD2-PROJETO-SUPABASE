package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.dao.CheckoutException;
import br.edu.ifpb.es.daw.dao.ConflitoDeVersaoException;
import br.edu.ifpb.es.daw.service.excecao.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Traduz erros para HTTP no formato RFC 7807 (issue #37).
 *
 * O TransactionalDataAccess embrulha toda exceção em RuntimeException, então
 * a causa real é procurada na cadeia: uma ApiException, a CheckoutException
 * do checkout ou o SQLState do PostgreSQL.
 *
 * | Origem                                   | HTTP |
 * | ---------------------------------------- | ---- |
 * | 42501 insufficient_privilege (RLS negou) | 403  |
 * | 23505 unique_violation                   | 409  |
 * | 23503 foreign_key_violation              | 409  |
 * | 23514 check_violation / 22P02            | 400  |
 * | 08xxx falha de conexão / 57014 timeout   | 503  |
 * | ConflitoDeVersaoException (bloqueio)      | 409  |
 * | CheckoutException de estoque             | 409  |
 * | Demais CheckoutException                 | 422  |
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Object> tratar(RuntimeException ex, WebRequest request) {
        ApiException api = procurar(ex, ApiException.class);
        if (api != null) {
            return responder(ex, api.getStatus(), api.getMessage(), request);
        }
        ConflitoDeVersaoException versao = procurar(ex, ConflitoDeVersaoException.class);
        if (versao != null) {
            ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, versao.getMessage());
            problema.setProperty("versaoInformada", versao.getVersaoInformada());
            problema.setProperty("versaoAtual", versao.getVersaoAtual());
            return handleExceptionInternal(ex, problema, new HttpHeaders(), HttpStatus.CONFLICT, request);
        }
        CheckoutException checkout = procurar(ex, CheckoutException.class);
        if (checkout != null) {
            HttpStatus status = checkout.getMessage() != null
                    && checkout.getMessage().toLowerCase().contains("estoque")
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_ENTITY;
            return responder(ex, status, checkout.getMessage(), request);
        }
        // Object store fora do ar ou recusando (issue #41). Sem detalhes do SDK na resposta.
        if (procurar(ex, software.amazon.awssdk.core.exception.SdkException.class) != null) {
            LOG.warn("Object store indisponível: {}", ex.getClass().getSimpleName());
            return responder(ex, HttpStatus.SERVICE_UNAVAILABLE, "Armazenamento de imagens indisponível", request);
        }
        // Pool sem conexão em 2 s (HikariCP): o estado SQL pode vir nulo.
        if (procurar(ex, java.sql.SQLTransientConnectionException.class) != null) {
            LOG.warn("Banco indisponível: nenhuma conexão no tempo limite");
            return responder(ex, HttpStatus.SERVICE_UNAVAILABLE, "Banco de dados indisponível", request);
        }
        SQLException sql = procurar(ex, SQLException.class);
        if (sql != null && sql.getSQLState() != null) {
            String estado = sql.getSQLState();
            if ("42501".equals(estado)) {
                return responder(ex, HttpStatus.FORBIDDEN, "Acesso negado pela política de segurança do banco", request);
            }
            if ("23505".equals(estado)) {
                return responder(ex, HttpStatus.CONFLICT, "Já existe um registro com esses dados", request);
            }
            if ("23503".equals(estado)) {
                return responder(ex, HttpStatus.CONFLICT,
                        "O registro está vinculado a outros dados e não pode ser alterado ou removido", request);
            }
            if ("23514".equals(estado) || "22P02".equals(estado) || "23502".equals(estado)) {
                return responder(ex, HttpStatus.BAD_REQUEST, "Dados inválidos para o banco", request);
            }
            if (estado.startsWith("08") || "57014".equals(estado)) {
                LOG.warn("Banco indisponível ou lento: {}", sql.getMessage());
                return responder(ex, HttpStatus.SERVICE_UNAVAILABLE, "Banco de dados indisponível", request);
            }
        }
        if (ex instanceof IllegalArgumentException) {
            return responder(ex, HttpStatus.BAD_REQUEST, ex.getMessage(), request);
        }
        LOG.error("Erro inesperado", ex);
        return responder(ex, HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<Map<String, String>> campos = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("campo", e.getField(),
                        "mensagem", e.getDefaultMessage() == null ? "inválido" : e.getDefaultMessage()))
                .toList();
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Dados inválidos");
        problema.setProperty("campos", campos);
        return handleExceptionInternal(ex, problema, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Títulos em português e o caminho da requisição em todo problema RFC 7807. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers,
                                                          HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problema) {
            problema.setTitle(titulo(statusCode.value()));
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    static String titulo(int status) {
        return switch (status) {
            case 400 -> "Requisição inválida";
            case 401 -> "Não autenticado";
            case 403 -> "Acesso negado";
            case 404 -> "Recurso não encontrado";
            case 405 -> "Método não permitido";
            case 409 -> "Conflito";
            case 415 -> "Tipo de conteúdo não suportado";
            case 422 -> "Regra de negócio violada";
            case 503 -> "Serviço indisponível";
            default -> status >= 500 ? "Erro interno" : "Erro";
        };
    }

    private ResponseEntity<Object> responder(Exception ex, HttpStatus status, String detalhe, WebRequest request) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        return handleExceptionInternal(ex, problema, new HttpHeaders(), status, request);
    }

    private static <T extends Throwable> T procurar(Throwable ex, Class<T> tipo) {
        Throwable atual = ex;
        int profundidade = 0;
        while (atual != null && profundidade++ < 10) {
            if (tipo.isInstance(atual)) {
                return tipo.cast(atual);
            }
            atual = atual.getCause();
        }
        return null;
    }
}
