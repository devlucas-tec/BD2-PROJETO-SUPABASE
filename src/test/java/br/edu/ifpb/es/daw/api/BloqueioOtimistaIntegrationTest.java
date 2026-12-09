package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.ApiTestSupport.Conta;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.CarrinhoDAO;
import br.edu.ifpb.es.daw.dao.CategoriaDAO;
import br.edu.ifpb.es.daw.dao.ClienteDAO;
import br.edu.ifpb.es.daw.dao.PedidoDAO;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.VendedorDAO;
import br.edu.ifpb.es.daw.dao.impl.CarrinhoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.CategoriaDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ClienteDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.PedidoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.VendedorDAOImpl;
import br.edu.ifpb.es.daw.entities.Carrinho;
import br.edu.ifpb.es.daw.entities.Categoria;
import br.edu.ifpb.es.daw.entities.Cliente;
import br.edu.ifpb.es.daw.entities.Vendedor;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static br.edu.ifpb.es.daw.api.ApiTestSupport.comJson;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.como;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issue #39: bloqueio otimista na edição de produto, pelo HTTP e contra o
 * PostgreSQL real. Pulada sem banco ou sem 18_produto_versao.sql.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BloqueioOtimistaIntegrationTest {

    private static final CategoriaDAO CATEGORIA_DAO = new CategoriaDAOImpl();
    private static final ProdutoDAO PRODUTO_DAO = new ProdutoDAOImpl();
    private static final PedidoDAO PEDIDO_DAO = new PedidoDAOImpl();
    private static final CarrinhoDAO CARRINHO_DAO = new CarrinhoDAOImpl();
    private static final ClienteDAO CLIENTE_DAO = new ClienteDAOImpl();
    private static final VendedorDAO VENDEDOR_DAO = new VendedorDAOImpl();

    private static Categoria categoria;
    private static final List<Long> CLIENTES = Collections.synchronizedList(new ArrayList<>());
    private static final List<Long> VENDEDORES = Collections.synchronizedList(new ArrayList<>());

    @Autowired
    private MockMvc mvc;

    @BeforeAll
    static void preparar() {
        ApiTestSupport.exigirBanco("public.produto", "src/main/sql/18_produto_versao.sql");
        boolean temVersao = JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () ->
                br.edu.ifpb.es.daw.dao.TransactionalDataAccess.executeInTransaction(conn -> {
                    try (var st = conn.prepareStatement("SELECT 1 FROM information_schema.columns "
                            + "WHERE table_name = 'produto' AND column_name = 'versao'");
                         var rs = st.executeQuery()) {
                        return rs.next();
                    }
                }));
        org.junit.jupiter.api.Assumptions.assumeTrue(temVersao, "Aplique 18_produto_versao.sql");
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            categoria = new Categoria();
            categoria.setNome("Categoria versao " + ApiTestSupport.sufixo());
            CATEGORIA_DAO.save(categoria);
        });
    }

    @AfterAll
    static void limpar() {
        if (categoria == null) {
            return;
        }
        for (Long id : CLIENTES) {
            JwtAuthenticationFilter.executeAuthenticated(id, "CLIENTE", () -> {
                Carrinho c = CARRINHO_DAO.findByCliente(id);
                if (c != null) {
                    CARRINHO_DAO.delete(c);
                }
            });
        }
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            for (Long id : CLIENTES) {
                PEDIDO_DAO.findByCliente(id).forEach(PEDIDO_DAO::delete);
                Cliente c = new Cliente();
                c.setId(id);
                CLIENTE_DAO.delete(c);
            }
            for (Long id : VENDEDORES) {
                PRODUTO_DAO.findByVendedor(id).forEach(PRODUTO_DAO::delete);
                Vendedor v = new Vendedor();
                v.setId(id);
                VENDEDOR_DAO.delete(v);
            }
            CATEGORIA_DAO.delete(categoria);
        });
    }

    private Conta vendedor(String rotulo) throws Exception {
        Conta v = ApiTestSupport.novoVendedor(mvc, rotulo);
        VENDEDORES.add(v.id());
        return v;
    }

    private long criarProduto(Conta dono, int estoque) throws Exception {
        String corpo = "{\"nome\":\"Versionado\",\"preco\":100.00,\"estoque\":" + estoque
                + ",\"idCategoria\":" + categoria.getId() + "}";
        JsonNode criado = json(mvc.perform(como(comJson(post("/produtos"), corpo), dono.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versao").value(0))
                .andReturn());
        return criado.get("id").asLong();
    }

    private String edicao(String nome, int estoque, long versao) {
        return "{\"nome\":\"" + nome + "\",\"preco\":120.00,\"estoque\":" + estoque
                + ",\"idCategoria\":" + categoria.getId() + ",\"versao\":" + versao + "}";
    }

    private JsonNode produto(long id) throws Exception {
        return json(mvc.perform(get("/produtos/" + id)).andReturn());
    }

    @Test
    @DisplayName("Duas edições simultâneas com a mesma versão: exatamente uma é aceita e a outra recebe 409")
    void edicoesSimultaneas() throws Exception {
        Conta dono = vendedor("concorrente");
        long id = criarProduto(dono, 10);

        for (int rodada = 0; rodada < 5; rodada++) {
            long versao = produto(id).get("versao").asLong();
            CountDownLatch largada = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            List<Future<Integer>> respostas = new ArrayList<>();
            for (String nome : List.of("Edicao A", "Edicao B")) {
                respostas.add(pool.submit(() -> {
                    largada.await();
                    int status = mvc.perform(como(comJson(put("/produtos/" + id), edicao(nome, 9, versao)),
                            dono.token())).andReturn().getResponse().getStatus();
                    // Cada thread do pool também precisa sair com o contexto limpo.
                    assertEquals(null, TenantContext.get());
                    return status;
                }));
            }
            largada.countDown();
            List<Integer> status = new ArrayList<>();
            for (Future<Integer> r : respostas) {
                status.add(r.get());
            }
            pool.shutdown();

            Collections.sort(status);
            assertEquals(List.of(200, 409), status, "rodada " + rodada);
            assertEquals(versao + 1, produto(id).get("versao").asLong(), "a versão sobe exatamente 1");
        }
    }

    @Test
    @DisplayName("Edição aceita sobe a versão em 1; repetir a versão antiga devolve 409 com a versão atual")
    void versaoSobeUm() throws Exception {
        Conta dono = vendedor("sobe");
        long id = criarProduto(dono, 5);

        mvc.perform(como(comJson(put("/produtos/" + id), edicao("V1", 5, 0)), dono.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versao").value(1));
        mvc.perform(como(comJson(put("/produtos/" + id), edicao("V1 de novo", 5, 0)), dono.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.versaoInformada").value(0))
                .andExpect(jsonPath("$.versaoAtual").value(1));
        assertEquals("V1", produto(id).get("nome").asText());
    }

    @Test
    @DisplayName("Depois de uma venda, PUT com a versão anterior devolve 409 e o estoque fica intacto")
    void vendaInvalidaVersaoAntiga() throws Exception {
        Conta dono = vendedor("venda");
        long id = criarProduto(dono, 10);
        long versaoLida = produto(id).get("versao").asLong();

        Conta cliente = ApiTestSupport.novoCliente(mvc, "venda");
        CLIENTES.add(cliente.id());
        mvc.perform(como(comJson(post("/carrinho/itens"), "{\"produtoId\":" + id + ",\"quantidade\":3}"),
                cliente.token())).andExpect(status().isOk());
        mvc.perform(como(post("/checkout"), cliente.token())).andExpect(status().isCreated());

        JsonNode depoisDaVenda = produto(id);
        assertEquals(7, depoisDaVenda.get("estoque").asInt());
        assertEquals(versaoLida + 1, depoisDaVenda.get("versao").asLong(), "o checkout também sobe a versão");

        // O vendedor tinha lido estoque 10 e tenta gravar 10 de volta.
        mvc.perform(como(comJson(put("/produtos/" + id), edicao("Sobrescreve", 10, versaoLida)), dono.token()))
                .andExpect(status().isConflict());
        assertEquals(7, produto(id).get("estoque").asInt());
    }

    @Test
    @DisplayName("Vendedor editando produto de outro recebe 403, nunca 409, mesmo com versão errada")
    void outroVendedorNaoVeVersao() throws Exception {
        Conta dono = vendedor("dono");
        Conta outro = vendedor("outro");
        long id = criarProduto(dono, 5);

        mvc.perform(como(comJson(put("/produtos/" + id), edicao("Invasao", 5, 999)), outro.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.versaoAtual").doesNotExist());
        mvc.perform(como(comJson(put("/produtos/" + id), edicao("Invasao", 5, 0)), outro.token()))
                .andExpect(status().isForbidden());
        mvc.perform(como(comJson(put("/produtos/" + Long.MAX_VALUE), edicao("Nada", 5, 0)), dono.token()))
                .andExpect(status().isNotFound());
        mvc.perform(como(comJson(put("/produtos/" + id), "{\"nome\":\"Sem versao\",\"preco\":1,\"estoque\":1,"
                        + "\"idCategoria\":" + categoria.getId() + "}"), dono.token()))
                .andExpect(status().isBadRequest());
    }
}
