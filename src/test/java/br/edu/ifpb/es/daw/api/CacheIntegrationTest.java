package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.ApiTestSupport.Conta;
import br.edu.ifpb.es.daw.cache.ArmazemCache;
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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static br.edu.ifpb.es.daw.api.ApiTestSupport.comJson;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.como;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issues #40 e #42 pelo HTTP, com PostgreSQL e Redis reais. Pulada sem banco
 * ou sem Redis acessível em REDIS_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CacheIntegrationTest {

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

    @Autowired
    private ArmazemCache armazem;

    @BeforeAll
    static void preparar() {
        ApiTestSupport.exigirBanco("public.produto", "src/main/sql/18_produto_versao.sql");
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            categoria = new Categoria();
            categoria.setNome("Categoria cache " + ApiTestSupport.sufixo());
            CATEGORIA_DAO.save(categoria);
        });
    }

    @BeforeEach
    void exigirRedis() {
        Assumptions.assumeTrue(armazem.ativo(), "Sem REDIS_URL: teste de cache pulado");
        String chave = "teste:" + UUID.randomUUID();
        armazem.gravar(chave, "1", Duration.ofSeconds(10));
        Assumptions.assumeTrue(armazem.ler(chave).isPresent(), "Redis de REDIS_URL inacessível");
        armazem.apagar(chave);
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

    private long criarProduto(Conta dono, String preco, int estoque) throws Exception {
        String corpo = "{\"nome\":\"Cacheado\",\"preco\":" + preco + ",\"estoque\":" + estoque
                + ",\"idCategoria\":" + categoria.getId() + "}";
        return json(mvc.perform(como(comJson(post("/produtos"), corpo), dono.token()))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }

    @Test
    @DisplayName("detalhe: MISS, HIT; depois do PUT volta MISS com o dado novo; preço exato")
    void detalheComEdicao() throws Exception {
        Conta dono = ApiTestSupport.novoVendedor(mvc, "cache");
        VENDEDORES.add(dono.id());
        long id = criarProduto(dono, "129.90", 10);

        mvc.perform(get("/produtos/" + id)).andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"));
        mvc.perform(get("/produtos/" + id)).andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "HIT"))
                .andExpect(jsonPath("$.preco").value(129.90))
                .andExpect(jsonPath("$.nome").value("Cacheado"));

        String edicao = "{\"nome\":\"Renomeado\",\"preco\":0.10,\"estoque\":10,\"idCategoria\":"
                + categoria.getId() + ",\"versao\":0}";
        mvc.perform(como(comJson(put("/produtos/" + id), edicao), dono.token())).andExpect(status().isOk());

        String corpo = mvc.perform(get("/produtos/" + id)).andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(jsonPath("$.nome").value("Renomeado"))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertTrue(corpo.contains("\"preco\":0.10"),
                "preço deveria manter a escala 0.10: " + corpo);
        mvc.perform(get("/produtos/" + id)).andExpect(header().string("X-Cache", "HIT"))
                .andExpect(jsonPath("$.nome").value("Renomeado"));
        org.junit.jupiter.api.Assertions.assertTrue(
                mvc.perform(get("/produtos/" + id)).andReturn().getResponse().getContentAsString()
                        .contains("\"preco\":0.10"), "preço do HIT deveria manter a escala 0.10");
    }

    @Test
    @DisplayName("detalhe: depois do checkout o estoque exibido já é o novo; inexistente é 404 sempre")
    void detalheComCheckout() throws Exception {
        Conta dono = ApiTestSupport.novoVendedor(mvc, "cachecheckout");
        VENDEDORES.add(dono.id());
        long id = criarProduto(dono, "50.00", 10);
        Conta cliente = ApiTestSupport.novoCliente(mvc, "cache");
        CLIENTES.add(cliente.id());

        mvc.perform(get("/produtos/" + id)).andExpect(header().string("X-Cache", "MISS"));
        mvc.perform(get("/produtos/" + id)).andExpect(header().string("X-Cache", "HIT"))
                .andExpect(jsonPath("$.estoque").value(10));

        mvc.perform(como(comJson(post("/carrinho/itens"), "{\"produtoId\":" + id + ",\"quantidade\":3}"),
                cliente.token())).andExpect(status().isOk());
        mvc.perform(como(post("/checkout"), cliente.token())).andExpect(status().isCreated());

        mvc.perform(get("/produtos/" + id)).andExpect(header().string("X-Cache", "MISS"))
                .andExpect(jsonPath("$.estoque").value(7));

        mvc.perform(get("/produtos/999999999")).andExpect(status().isNotFound());
        mvc.perform(get("/produtos/999999999")).andExpect(status().isNotFound());
        org.junit.jupiter.api.Assertions.assertTrue(armazem.ler("produto:999999999").isEmpty());
    }

    @Test
    @DisplayName("vitrine: MISS e depois HIT para o mesmo filtro; ordem inválida é 400")
    void vitrine() throws Exception {
        Conta dono = ApiTestSupport.novoVendedor(mvc, "vitrine");
        VENDEDORES.add(dono.id());
        criarProduto(dono, "30.00", 1);
        criarProduto(dono, "10.00", 1);

        String url = "/produtos?vendedor=" + dono.id() + "&ordem=preco";
        // Ids se repetem quando o banco é recriado: descarta cópia de uma execução anterior.
        armazem.apagar(br.edu.ifpb.es.daw.cache.VitrineCache.chave(null, dono.id(), 0, 20, "PRECO"));
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(header().doesNotExist("X-Data-Stale"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.itens[0].preco").value(10.00));
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "HIT"))
                .andExpect(jsonPath("$.itens[1].preco").value(30.00));

        mvc.perform(get("/produtos?ordem=qualquer")).andExpect(status().isBadRequest());
    }
}
