package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.ApiTestSupport.Conta;
import br.edu.ifpb.es.daw.config.AppEnv;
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
import br.edu.ifpb.es.daw.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static br.edu.ifpb.es.daw.api.ApiTestSupport.como;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.comJson;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issue #37: camada HTTP com JWT real sobre os DAOs JDBC, conectada como
 * app_ecommerce. Cria os próprios usuários pelos endpoints e remove tudo o
 * que criou. Pulada sem banco, sem JWT_SECRET ou sem 16_auth_login.sql.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    private static final CarrinhoDAO CARRINHO_DAO = new CarrinhoDAOImpl();
    private static final CategoriaDAO CATEGORIA_DAO = new CategoriaDAOImpl();
    private static final ProdutoDAO PRODUTO_DAO = new ProdutoDAOImpl();
    private static final PedidoDAO PEDIDO_DAO = new PedidoDAOImpl();
    private static final ClienteDAO CLIENTE_DAO = new ClienteDAOImpl();
    private static final VendedorDAO VENDEDOR_DAO = new VendedorDAOImpl();

    private static Categoria categoria;
    private static final List<Long> CLIENTES = new ArrayList<>();
    private static final List<Long> VENDEDORES = new ArrayList<>();

    @Autowired
    private MockMvc mvc;

    @BeforeAll
    static void preparar() {
        ApiTestSupport.exigirBanco("auth_buscar_credencial", "src/main/sql/16_auth_login.sql");
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            categoria = new Categoria();
            categoria.setNome("Categoria API " + ApiTestSupport.sufixo());
            CATEGORIA_DAO.save(categoria);
        });
    }

    @AfterEach
    void contextoSempreLimpo() {
        // MockMvc executa na thread do teste: o TenantContext tem que estar vazio
        // depois de cada requisição, inclusive das que terminaram em erro.
        assertNull(TenantContext.get(), "TenantContext vazou para fora da requisição");
    }

    @AfterAll
    static void limpar() {
        if (categoria == null) {
            return;
        }
        // carrinho_delete só alcança o próprio dono, por isso cada cliente apaga o seu.
        for (Long id : CLIENTES) {
            JwtAuthenticationFilter.executeAuthenticated(id, "CLIENTE", () -> {
                Carrinho carrinho = CARRINHO_DAO.findByCliente(id);
                if (carrinho != null) {
                    CARRINHO_DAO.delete(carrinho);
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

    private Conta cliente(String rotulo) throws Exception {
        Conta c = ApiTestSupport.novoCliente(mvc, rotulo);
        CLIENTES.add(c.id());
        return c;
    }

    private Conta vendedor(String rotulo) throws Exception {
        Conta v = ApiTestSupport.novoVendedor(mvc, rotulo);
        VENDEDORES.add(v.id());
        return v;
    }

    private long criarProduto(Conta vendedor, String preco, int estoque) throws Exception {
        String corpo = "{\"nome\":\"Produto " + ApiTestSupport.sufixo() + "\",\"preco\":" + preco
                + ",\"estoque\":" + estoque + ",\"idCategoria\":" + categoria.getId() + "}";
        return json(mvc.perform(como(comJson(post("/produtos"), corpo), vendedor.token()))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }

    // ---------- autenticação ----------

    @Test
    @DisplayName("Login correto devolve token; senha errada e e-mail inexistente devolvem 401 com a mesma mensagem")
    void login() throws Exception {
        Conta ana = cliente("login");

        mvc.perform(comJson(post("/auth/login"),
                        "{\"email\":\"" + ana.email() + "\",\"senha\":\"" + ApiTestSupport.SENHA + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andExpect(jsonPath("$.role").value("CLIENTE"))
                .andExpect(jsonPath("$.usuarioId").value(ana.id()));

        String senhaErrada = json(mvc.perform(comJson(post("/auth/login"),
                        "{\"email\":\"" + ana.email() + "\",\"senha\":\"Errada@123\"}"))
                .andExpect(status().isUnauthorized()).andReturn()).get("detail").asText();
        String emailInexistente = json(mvc.perform(comJson(post("/auth/login"),
                        "{\"email\":\"nao.existe." + ApiTestSupport.sufixo() + "@teste.local\",\"senha\":\"Errada@123\"}"))
                .andExpect(status().isUnauthorized()).andReturn()).get("detail").asText();
        assertEquals(senhaErrada, emailInexistente);
    }

    @Test
    @DisplayName("Token adulterado, expirado ou com esquema errado devolve 401; sem token segue anônimo")
    void tokenInvalido() throws Exception {
        Conta ana = cliente("token");

        mvc.perform(get("/pedidos").header("Authorization", "Bearer " + ana.token() + "x"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/pedidos").header("Authorization", "Basic " + ana.token()))
                .andExpect(status().isUnauthorized());

        JwtService doPassado = new JwtService(AppEnv.get("JWT_SECRET"), Duration.ofHours(2),
                Clock.fixed(Instant.now().minus(Duration.ofHours(3)), ZoneOffset.UTC));
        String expirado = doPassado.emitir(ana.id(), "CLIENTE").valor();
        mvc.perform(get("/pedidos").header("Authorization", "Bearer " + expirado))
                .andExpect(status().isUnauthorized());

        // Sem token: rota pública responde, rota protegida pede autenticação.
        mvc.perform(get("/categorias")).andExpect(status().isOk());
        mvc.perform(get("/pedidos")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Cadastro público não cria ADMIN e recusa e-mail repetido com 409")
    void cadastro() throws Exception {
        Conta ana = cliente("cadastro");

        mvc.perform(comJson(post("/clientes"),
                        "{\"nome\":\"Outra\",\"email\":\"" + ana.email() + "\",\"senha\":\"" + ApiTestSupport.SENHA + "\"}"))
                .andExpect(status().isConflict());
        // Campo role no corpo é ignorado: o papel é fixado pelo cadastro.
        String email = "papel." + ApiTestSupport.sufixo() + "@teste.local";
        JsonNode criado = json(mvc.perform(comJson(post("/clientes"),
                        "{\"nome\":\"Esperto\",\"email\":\"" + email + "\",\"senha\":\""
                                + ApiTestSupport.SENHA + "\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated()).andReturn());
        CLIENTES.add(criado.get("id").asLong());
        assertEquals("CLIENTE", criado.get("role").asText());
        mvc.perform(comJson(post("/admins"), "{}")).andExpect(status().isNotFound());
    }

    // ---------- catálogo ----------

    @Test
    @DisplayName("O papel e a loja vêm do token: cliente não cria produto e vendedor não cria na loja de outro")
    void papelSoDoToken() throws Exception {
        Conta cliente = cliente("papel");
        Conta lojaX = vendedor("x");
        Conta lojaY = vendedor("y");

        String corpo = "{\"nome\":\"Invasor\",\"preco\":10.00,\"estoque\":1,\"idCategoria\":"
                + categoria.getId() + ",\"idVendedor\":" + lojaY.id() + "}";
        mvc.perform(como(comJson(post("/produtos"), corpo), cliente.token()))
                .andExpect(status().isForbidden());
        mvc.perform(comJson(post("/produtos"), corpo)).andExpect(status().isUnauthorized());

        // O vendedor X manda idVendedor = Y no corpo, mas o produto nasce na loja X.
        mvc.perform(como(comJson(post("/produtos"), corpo), lojaX.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idVendedor").value(lojaX.id()));
    }

    @Test
    @DisplayName("Vendedor edita e remove só os próprios produtos; vitrine é pública e paginada")
    void escritaDeProduto() throws Exception {
        Conta lojaX = vendedor("dono");
        Conta lojaY = vendedor("intruso");
        long id = criarProduto(lojaX, "99.90", 5);

        String edicao = "{\"nome\":\"Editado\",\"preco\":89.90,\"estoque\":4,\"idCategoria\":" + categoria.getId()
                + ",\"versao\":0}";
        mvc.perform(como(comJson(put("/produtos/" + id), edicao), lojaY.token()))
                .andExpect(status().isForbidden());
        mvc.perform(como(delete("/produtos/" + id), lojaY.token()))
                .andExpect(status().isForbidden());
        mvc.perform(como(comJson(put("/produtos/" + id), edicao), lojaX.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Editado"))
                .andExpect(jsonPath("$.preco").value(89.90));

        mvc.perform(get("/produtos").param("vendedor", String.valueOf(lojaX.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.itens[0].id").value(id));
        mvc.perform(get("/produtos/" + Long.MAX_VALUE)).andExpect(status().isNotFound());

        mvc.perform(como(delete("/produtos/" + id), lojaX.token())).andExpect(status().isNoContent());
        mvc.perform(get("/produtos/" + id)).andExpect(status().isNotFound());
    }

    // ---------- compra ----------

    @Test
    @DisplayName("Carrinho, checkout e cancelamento pelo HTTP, com estoque baixado no banco")
    void fluxoDeCompra() throws Exception {
        Conta ana = cliente("compra");
        Conta loja = vendedor("compra");
        long produto = criarProduto(loja, "50.00", 3);

        mvc.perform(como(post("/checkout"), ana.token()))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(como(comJson(post("/carrinho/itens"), "{\"produtoId\":" + produto + ",\"quantidade\":4}"), ana.token()))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(como(comJson(post("/carrinho/itens"), "{\"produtoId\":" + produto + ",\"quantidade\":2}"), ana.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100.00));

        JsonNode pedido = json(mvc.perform(como(post("/checkout"), ana.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.valorTotal").value(100.00))
                .andExpect(jsonPath("$.itens[0].quantidade").value(2))
                .andReturn());
        mvc.perform(get("/produtos/" + produto)).andExpect(jsonPath("$.estoque").value(1));
        mvc.perform(como(get("/carrinho"), ana.token())).andExpect(jsonPath("$.itens.length()").value(0));

        long idPedido = pedido.get("id").asLong();
        mvc.perform(como(post("/pedidos/" + idPedido + "/cancelar"), ana.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"));
        // #38: cancelar devolve ao estoque o que o checkout baixou, uma única vez.
        mvc.perform(get("/produtos/" + produto)).andExpect(jsonPath("$.estoque").value(3));
        mvc.perform(como(post("/pedidos/" + idPedido + "/cancelar"), ana.token()))
                .andExpect(status().isConflict());
        mvc.perform(get("/produtos/" + produto)).andExpect(jsonPath("$.estoque").value(3));
    }

    @Test
    @DisplayName("Isolamento por HTTP: cliente A não vê dados do cliente B e vendedor não vê pagamento")
    void isolamentoPorHttp() throws Exception {
        Conta a = cliente("a");
        Conta b = cliente("b");
        Conta loja = vendedor("iso");
        long produto = criarProduto(loja, "20.00", 10);

        mvc.perform(como(comJson(post("/carrinho/itens"), "{\"produtoId\":" + produto + ",\"quantidade\":1}"), b.token()));
        long pedidoB = json(mvc.perform(como(post("/checkout"), b.token())).andReturn()).get("id").asLong();
        mvc.perform(como(comJson(post("/pedidos/" + pedidoB + "/pagamento"), "{\"metodo\":\"PIX\"}"), b.token()))
                .andExpect(status().isCreated());
        mvc.perform(como(comJson(post("/enderecos"),
                        "{\"rua\":\"Rua B\",\"numero\":\"1\",\"cep\":\"58000-000\",\"cidade\":\"JP\",\"estado\":\"PB\"}"),
                b.token())).andExpect(status().isCreated());

        // Cliente A
        mvc.perform(como(get("/pedidos/" + pedidoB), a.token())).andExpect(status().isNotFound());
        mvc.perform(como(get("/pedidos/" + pedidoB + "/pagamento"), a.token())).andExpect(status().isNotFound());
        mvc.perform(como(get("/pedidos"), a.token())).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(como(get("/enderecos"), a.token())).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(como(comJson(post("/pedidos/" + pedidoB + "/pagamento"), "{\"metodo\":\"PIX\"}"), a.token()))
                .andExpect(status().isNotFound());
        mvc.perform(como(post("/pedidos/" + pedidoB + "/cancelar"), a.token())).andExpect(status().isNotFound());

        // Vendedor do produto vê o pedido, mas não o pagamento.
        mvc.perform(como(get("/pedidos/" + pedidoB), loja.token())).andExpect(status().isOk());
        mvc.perform(como(get("/pedidos/" + pedidoB + "/pagamento"), loja.token())).andExpect(status().isNotFound());

        // Dono vê tudo.
        mvc.perform(como(get("/pedidos/" + pedidoB + "/pagamento"), b.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDENTE"));
    }

    @Test
    @DisplayName("Cliente não aprova o próprio pagamento: rota exclusiva de ADMIN responde 403")
    void clienteNaoAprovaPagamento() throws Exception {
        Conta a = cliente("pagto");
        mvc.perform(como(comJson(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/pagamentos/1"), "{\"status\":\"APROVADO\"}"), a.token()))
                .andExpect(status().isForbidden());
    }
}
