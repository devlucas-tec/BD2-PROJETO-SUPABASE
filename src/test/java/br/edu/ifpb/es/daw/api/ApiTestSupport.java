package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.config.AppEnv;
import br.edu.ifpb.es.daw.dao.TransactionalDataAccess;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicLong;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Apoio aos testes da API: pula a classe sem banco configurado e cria
 * usuários e tokens reais pelos próprios endpoints de cadastro e login.
 */
public final class ApiTestSupport {

    public static final String SENHA = "Senha@Teste123";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicLong SEQ = new AtomicLong();

    private ApiTestSupport() {
    }

    /** Pula a classe sem .env/variáveis ou sem o script indicado aplicado. */
    public static void exigirBanco(String funcaoOuTabela, String script) {
        Assumptions.assumeTrue(AppEnv.get("DB_URL") != null, "Sem DB_URL: teste de integração pulado");
        Assumptions.assumeTrue(AppEnv.get("JWT_SECRET") != null, "Sem JWT_SECRET: teste da API pulado");
        boolean existe;
        try {
            existe = JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () ->
                    TransactionalDataAccess.executeInTransaction(conn -> {
                        try (PreparedStatement st = conn.prepareStatement(
                                "SELECT to_regclass(?) IS NOT NULL OR EXISTS (SELECT 1 FROM pg_proc WHERE proname = ?)")) {
                            st.setString(1, funcaoOuTabela);
                            st.setString(2, funcaoOuTabela);
                            try (ResultSet rs = st.executeQuery()) {
                                rs.next();
                                return rs.getBoolean(1);
                            }
                        }
                    }));
        } catch (RuntimeException e) {
            existe = false;
        }
        Assumptions.assumeTrue(existe, "Aplique " + script + " para rodar este teste");
    }

    public static String sufixo() {
        return System.currentTimeMillis() + "" + SEQ.incrementAndGet();
    }

    public static JsonNode json(MvcResult r) throws Exception {
        String corpo = r.getResponse().getContentAsString();
        return corpo.isEmpty() ? JSON.nullNode() : JSON.readTree(corpo);
    }

    public static MockHttpServletRequestBuilder comJson(MockHttpServletRequestBuilder req, String corpo) {
        return req.contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    public static MockHttpServletRequestBuilder como(MockHttpServletRequestBuilder req, String token) {
        return req.header("Authorization", "Bearer " + token);
    }

    public record Conta(Long id, String email, String token) {}

    public static Conta novoCliente(MockMvc mvc, String rotulo) throws Exception {
        String email = "cli." + rotulo + "." + sufixo() + "@teste.local";
        JsonNode criado = json(mvc.perform(comJson(post("/clientes"),
                "{\"nome\":\"Cliente " + rotulo + "\",\"email\":\"" + email + "\",\"senha\":\"" + SENHA + "\"}"))
                .andReturn());
        return new Conta(criado.get("id").asLong(), email, login(mvc, email));
    }

    public static Conta novoVendedor(MockMvc mvc, String rotulo) throws Exception {
        String email = "vend." + rotulo + "." + sufixo() + "@teste.local";
        String doc = String.valueOf(System.nanoTime()).substring(0, 14);
        JsonNode criado = json(mvc.perform(comJson(post("/vendedores"),
                "{\"nome\":\"Vendedor " + rotulo + "\",\"email\":\"" + email + "\",\"senha\":\"" + SENHA
                        + "\",\"razaoSocial\":\"Loja " + rotulo + "\",\"cnpjCpf\":\"" + doc + "\"}"))
                .andReturn());
        return new Conta(criado.get("id").asLong(), email, login(mvc, email));
    }

    public static String login(MockMvc mvc, String email) throws Exception {
        return json(mvc.perform(comJson(post("/auth/login"),
                "{\"email\":\"" + email + "\",\"senha\":\"" + SENHA + "\"}")).andReturn()).get("token").asText();
    }
}
