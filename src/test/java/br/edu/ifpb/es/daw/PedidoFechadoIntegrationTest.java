package br.edu.ifpb.es.daw;

import br.edu.ifpb.es.daw.api.ApiTestSupport;
import br.edu.ifpb.es.daw.dao.*;
import br.edu.ifpb.es.daw.dao.impl.*;
import br.edu.ifpb.es.daw.entities.*;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Issue #38: depois do checkout, o cliente não reescreve o próprio pedido.
 * Conecta como app_ecommerce; pulada sem banco ou sem 17_endurecer_pedido.sql.
 */
class PedidoFechadoIntegrationTest {

    private static final CategoriaDAO CATEGORIA_DAO = new CategoriaDAOImpl();
    private static final ClienteDAO CLIENTE_DAO = new ClienteDAOImpl();
    private static final VendedorDAO VENDEDOR_DAO = new VendedorDAOImpl();
    private static final ProdutoDAO PRODUTO_DAO = new ProdutoDAOImpl();
    private static final CarrinhoDAO CARRINHO_DAO = new CarrinhoDAOImpl();
    private static final ItemCarrinhoDAO ITEM_CARRINHO_DAO = new ItemCarrinhoDAOImpl();
    private static final PedidoDAO PEDIDO_DAO = new PedidoDAOImpl();
    private static final ItemPedidoDAO ITEM_PEDIDO_DAO = new ItemPedidoDAOImpl();

    private static Categoria categoria;
    private static Cliente cliente;
    private static Vendedor vendedor;
    private static Produto produto;

    @BeforeAll
    static void montar() {
        ApiTestSupport.exigirBanco("cancelar_pedido", "src/main/sql/17_endurecer_pedido.sql");
        String s = ApiTestSupport.sufixo();
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            categoria = new Categoria();
            categoria.setNome("Cat fechado " + s);
            CATEGORIA_DAO.save(categoria);
            cliente = new Cliente();
            cliente.setNome("Cliente fechado");
            cliente.setEmail("fechado." + s + "@teste.local");
            cliente.setSenhaHash("x");
            CLIENTE_DAO.save(cliente);
            vendedor = new Vendedor();
            vendedor.setNome("Vendedor fechado");
            vendedor.setEmail("vend.fechado." + s + "@teste.local");
            vendedor.setSenhaHash("x");
            vendedor.setRazaoSocial("Loja fechado");
            vendedor.setCnpjCpf(s.substring(0, Math.min(14, s.length())));
            VENDEDOR_DAO.save(vendedor);
        });
        JwtAuthenticationFilter.executeAuthenticated(vendedor.getId(), "VENDEDOR", () -> {
            produto = new Produto();
            produto.setNome("Produto fechado");
            produto.setPreco(new BigDecimal("40.00"));
            produto.setEstoque(10);
            produto.setIdCategoria(categoria.getId());
            produto.setIdVendedor(vendedor.getId());
            PRODUTO_DAO.save(produto);
        });
    }

    @AfterAll
    static void limpar() {
        if (cliente == null) {
            return;
        }
        JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE", () -> {
            Carrinho c = CARRINHO_DAO.findByCliente(cliente.getId());
            if (c != null) {
                CARRINHO_DAO.delete(c);
            }
        });
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            PEDIDO_DAO.findByCliente(cliente.getId()).forEach(PEDIDO_DAO::delete);
            CLIENTE_DAO.delete(cliente);
            PRODUTO_DAO.delete(produto);
            VENDEDOR_DAO.delete(vendedor);
            CATEGORIA_DAO.delete(categoria);
        });
    }

    private Pedido comprar(int quantidade) {
        return JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE", () -> {
            Carrinho c = CARRINHO_DAO.criarParaCliente(cliente.getId());
            ITEM_CARRINHO_DAO.adicionarItem(new ItemCarrinho(c.getId(), produto.getId(), quantidade, produto.getPreco()));
            return PEDIDO_DAO.checkout(null);
        });
    }

    private static String sqlStateComoCliente(String sql) {
        try {
            JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE", () ->
                    TransactionalDataAccess.executeInTransactionVoid(conn -> {
                        try (PreparedStatement st = conn.prepareStatement(sql)) {
                            st.executeUpdate();
                        }
                    }));
            return "ok";
        } catch (RuntimeException e) {
            return e.getCause() instanceof SQLException s ? s.getSQLState() : e.toString();
        }
    }

    @Test
    @DisplayName("Cliente recebe negativa ao alterar o total do pedido fechado; itens ficam intactos")
    void clienteNaoReescrevePedido() {
        Pedido pedido = comprar(2);

        assertEquals("42501", sqlStateComoCliente(
                "UPDATE pedido SET valor_total = 0 WHERE id_pedido = " + pedido.getId()));
        assertEquals("42501", sqlStateComoCliente(
                "UPDATE pedido SET status = 'CONFIRMADO' WHERE id_pedido = " + pedido.getId()));
        // Itens: a policy só deixa o ADMIN alterar ou apagar (0 linhas para o cliente).
        sqlStateComoCliente("UPDATE item_pedido SET preco_unitario = 0.01, quantidade = 99 WHERE id_pedido = " + pedido.getId());
        sqlStateComoCliente("DELETE FROM item_pedido WHERE id_pedido = " + pedido.getId());

        List<ItemPedido> itens = JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE",
                () -> ITEM_PEDIDO_DAO.findByPedido(pedido.getId()));
        assertEquals(1, itens.size());
        assertEquals(2, itens.get(0).getQuantidade());
        assertEquals(0, new BigDecimal("40.00").compareTo(itens.get(0).getPrecoUnitario()));
        Pedido relido = JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE",
                () -> PEDIDO_DAO.findById(pedido.getId()));
        assertEquals(0, new BigDecimal("80.00").compareTo(relido.getValorTotal()));
    }

    @Test
    @DisplayName("Checkout continua funcionando e o cancelamento devolve o estoque uma única vez")
    void cancelamentoDevolveEstoque() {
        int antes = PRODUTO_DAO.findById(produto.getId()).getEstoque();
        Pedido pedido = comprar(3);
        assertEquals(antes - 3, PRODUTO_DAO.findById(produto.getId()).getEstoque());

        JwtAuthenticationFilter.executeAuthenticated(cliente.getId(), "CLIENTE", () -> PEDIDO_DAO.cancelar(pedido.getId()));
        assertEquals(antes, PRODUTO_DAO.findById(produto.getId()).getEstoque());

        assertThrows(CheckoutException.class, () -> JwtAuthenticationFilter.executeAuthenticated(
                cliente.getId(), "CLIENTE", () -> PEDIDO_DAO.cancelar(pedido.getId())));
        assertEquals(antes, PRODUTO_DAO.findById(produto.getId()).getEstoque());
    }
}
