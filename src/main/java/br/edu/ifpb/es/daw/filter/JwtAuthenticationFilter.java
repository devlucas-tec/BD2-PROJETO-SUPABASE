package br.edu.ifpb.es.daw.filter;

import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.security.JwtService;
import br.edu.ifpb.es.daw.security.TokenInvalidoException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * Filtro de autenticação HTTP (issue #37).
 *
 * FLUXO DE UMA REQUISIÇÃO:
 * 1. Lê o cabeçalho "Authorization: Bearer &lt;token&gt;"
 * 2. Valida assinatura e expiração e extrai o id (sub) e o papel (role)
 * 3. Preenche o TenantContext
 * 4. Segue a cadeia: os DAOs abrem a transação e o TransactionalDataAccess
 *    aplica set_config, e o RLS passa a valer
 * 5. Limpa o TenantContext no finally, sempre, inclusive quando há erro
 *
 * SEM TOKEN: a requisição segue como anônima (TenantContext vazio).
 * TOKEN INVÁLIDO, ADULTERADO OU EXPIRADO: 401, sem chegar ao controller.
 *
 * O papel vem SOMENTE do token. Nenhum endpoint lê papel ou id de usuário do
 * corpo da requisição para decidir acesso.
 *
 * REQUISIÇÕES ANÔNIMAS E O POOLER:
 * Contexto vazio NÃO garante que o Postgres veja NULL: sob o pooler o
 * backend pode ter sido usado antes por uma requisição autenticada, e o GUC
 * é herdado como string vazia. As policies tratam esse caso com
 * NULLIF(current_setting(...), '') antes do cast.
 *
 * Os métodos estáticos executeAuthenticated/executeAnonymous continuam
 * disponíveis para os usos fora do HTTP (carga inicial, testes e classes
 * main), com a mesma garantia de limpeza no finally.
 */
public class JwtAuthenticationFilter implements Filter {

    private static final String PREFIXO_BEARER = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest http = (HttpServletRequest) request;
        HttpServletResponse resposta = (HttpServletResponse) response;
        String autorizacao = http.getHeader("Authorization");

        try {
            if (autorizacao == null || autorizacao.isBlank()) {
                TenantContext.clear();
                chain.doFilter(request, response);
                return;
            }
            if (!autorizacao.startsWith(PREFIXO_BEARER)) {
                responderNaoAutenticado(http, resposta, "Use o esquema Bearer no cabeçalho Authorization");
                return;
            }
            JwtService.Identidade identidade;
            try {
                identidade = jwtService.validar(autorizacao.substring(PREFIXO_BEARER.length()).trim());
            } catch (TokenInvalidoException e) {
                responderNaoAutenticado(http, resposta, "Token inválido ou expirado");
                return;
            }
            TenantContext.set(identidade.usuarioId(), identidade.role());
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private static void responderNaoAutenticado(HttpServletRequest request, HttpServletResponse response,
                                                String detalhe) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "Bearer error=\"invalid_token\"");
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String corpo = "{\"type\":\"about:blank\",\"title\":\"Não autenticado\",\"status\":401,"
                + "\"detail\":\"" + detalhe + "\",\"instance\":\"" + request.getRequestURI().replace("\"", "") + "\"}";
        response.getWriter().write(corpo);
    }

    /**
     * Executa uma ação dentro de um contexto autenticado, fora do HTTP.
     *
     * @param usuarioId ID do usuário extraído do JWT
     * @param role      papel do usuário ("ADMIN", "CLIENTE" ou "VENDEDOR")
     * @param action    a lógica de negócio a executar
     * @param <T>       tipo de retorno
     * @return o resultado da ação
     */
    public static <T> T executeAuthenticated(Long usuarioId, String role, Supplier<T> action) {
        try {
            TenantContext.set(usuarioId, role);
            return action.get();
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * Versão void para operações que não retornam valor
     * (save, update, delete, deleteAll).
     */
    public static void executeAuthenticated(Long usuarioId, String role, Runnable action) {
        executeAuthenticated(usuarioId, role, () -> {
            action.run();
            return null;
        });
    }

    /**
     * Executa uma ação sem autenticação (anônima).
     *
     * O TenantContext permanece null durante toda a execução.
     * Isso cobre casos como:
     * - POST /clientes (cadastro público)
     * - GET /produtos (listagem pública)
     *
     * @param action a lógica de negócio a executar
     * @param <T>    tipo de retorno
     * @return o resultado da ação
     */
    public static <T> T executeAnonymous(Supplier<T> action) {
        try {
            // Não chama TenantContext.set() — contexto permanece null
            return action.get();
        } finally {
            // Safety: garante que nada vaze, mesmo que alguém
            // tenha setado o contexto antes erroneamente
            TenantContext.clear();
        }
    }

    /**
     * Versão void para operações anônimas sem retorno.
     */
    public static void executeAnonymous(Runnable action) {
        executeAnonymous(() -> {
            action.run();
            return null;
        });
    }
}