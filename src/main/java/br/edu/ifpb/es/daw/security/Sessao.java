package br.edu.ifpb.es.daw.security;

import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.service.excecao.AcessoNegadoException;
import br.edu.ifpb.es.daw.service.excecao.NaoAutenticadoException;

import java.util.Arrays;

/**
 * Atalhos para a identidade da requisição atual, lida do TenantContext que o
 * JwtAuthenticationFilter preencheu a partir do token.
 *
 * Estas checagens só antecipam a resposta HTTP certa (401 ou 403). Quem
 * garante o isolamento continua sendo o RLS no banco.
 */
public final class Sessao {

    public static final String ADMIN = "ADMIN";
    public static final String CLIENTE = "CLIENTE";
    public static final String VENDEDOR = "VENDEDOR";

    private Sessao() {
    }

    public static TenantContext.TenantInfo exigirAutenticado() {
        TenantContext.TenantInfo info = TenantContext.get();
        if (info == null) {
            throw new NaoAutenticadoException("Esta operação exige autenticação");
        }
        return info;
    }

    public static TenantContext.TenantInfo exigirPapel(String... papeis) {
        TenantContext.TenantInfo info = exigirAutenticado();
        if (Arrays.stream(papeis).noneMatch(p -> p.equals(info.role()))) {
            throw new AcessoNegadoException("Operação não permitida para o papel " + info.role());
        }
        return info;
    }

    public static boolean eAdmin() {
        TenantContext.TenantInfo info = TenantContext.get();
        return info != null && ADMIN.equals(info.role());
    }
}
