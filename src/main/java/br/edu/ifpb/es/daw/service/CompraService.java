package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.CompraDTOs.CarrinhoResponse;
import br.edu.ifpb.es.daw.api.dto.CompraDTOs.ItemCarrinhoResponse;
import br.edu.ifpb.es.daw.api.dto.CompraDTOs.PedidoResponse;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.CarrinhoDAO;
import br.edu.ifpb.es.daw.dao.ItemCarrinhoDAO;
import br.edu.ifpb.es.daw.dao.ItemPedidoDAO;
import br.edu.ifpb.es.daw.dao.PedidoDAO;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.impl.CarrinhoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ItemCarrinhoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ItemPedidoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.PedidoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.entities.Carrinho;
import br.edu.ifpb.es.daw.entities.ItemCarrinho;
import br.edu.ifpb.es.daw.entities.ItemPedido;
import br.edu.ifpb.es.daw.entities.Pedido;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.entities.StatusPedido;
import br.edu.ifpb.es.daw.security.Sessao;
import br.edu.ifpb.es.daw.service.excecao.ConflitoException;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.RegraDeNegocioException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Carrinho, checkout e pedidos (issue #37).
 *
 * O checkout é a operação CP da aplicação: roda inteiro em uma transação
 * (PedidoDAOImpl.checkout) e valida estoque e preço no banco, nunca em cache.
 */
@Service
public class CompraService {

    private final ProdutoDAO produtoDAO = new ProdutoDAOImpl();
    private final CarrinhoDAO carrinhoDAO = new CarrinhoDAOImpl();
    private final ItemCarrinhoDAO itemCarrinhoDAO = new ItemCarrinhoDAOImpl();
    private final PedidoDAO pedidoDAO = new PedidoDAOImpl();
    private final ItemPedidoDAO itemPedidoDAO = new ItemPedidoDAOImpl();
    private final List<PosCheckoutListener> ouvintes;

    /**
     * Avisado depois do commit de uma operação que mexeu no estoque (checkout
     * e cancelamento): o cache, por exemplo, invalida esses produtos.
     */
    public interface PosCheckoutListener {
        void aposCheckout(List<Long> idsProdutos);
    }

    public CompraService(ObjectProvider<PosCheckoutListener> ouvintes) {
        this.ouvintes = ouvintes.orderedStream().toList();
    }

    // ---------- carrinho ----------

    public CarrinhoResponse verCarrinho() {
        TenantContext.TenantInfo cliente = Sessao.exigirPapel(Sessao.CLIENTE);
        Carrinho carrinho = carrinhoDAO.findByCliente(cliente.usuarioId());
        if (carrinho == null) {
            return new CarrinhoResponse(null, List.of(), BigDecimal.ZERO);
        }
        return montar(carrinho.getId());
    }

    public CarrinhoResponse adicionarItem(Long produtoId, int quantidade) {
        TenantContext.TenantInfo cliente = Sessao.exigirPapel(Sessao.CLIENTE);
        Produto produto = produtoDAO.findById(produtoId);
        if (produto == null) {
            throw new NaoEncontradoException("Produto não encontrado: " + produtoId);
        }
        Carrinho carrinho = carrinhoDAO.criarParaCliente(cliente.usuarioId());
        int jaNoCarrinho = itemCarrinhoDAO.listarPorCarrinho(carrinho.getId()).stream()
                .filter(i -> i.getProdutoId().equals(produtoId))
                .mapToInt(ItemCarrinho::getQuantidade)
                .sum();
        if (jaNoCarrinho + quantidade > produto.getEstoque()) {
            throw new RegraDeNegocioException("Estoque insuficiente: há " + produto.getEstoque()
                    + " unidade(s) de " + produto.getNome());
        }
        itemCarrinhoDAO.adicionarItem(new ItemCarrinho(carrinho.getId(), produtoId, quantidade, produto.getPreco()));
        carrinhoDAO.atualizarDataAtualizacao(carrinho.getId());
        return montar(carrinho.getId());
    }

    public CarrinhoResponse removerItem(Long produtoId) {
        TenantContext.TenantInfo cliente = Sessao.exigirPapel(Sessao.CLIENTE);
        Carrinho carrinho = carrinhoDAO.findByCliente(cliente.usuarioId());
        if (carrinho == null) {
            throw new NaoEncontradoException("Carrinho vazio");
        }
        itemCarrinhoDAO.removerItem(carrinho.getId(), produtoId);
        carrinhoDAO.atualizarDataAtualizacao(carrinho.getId());
        return montar(carrinho.getId());
    }

    public void esvaziarCarrinho() {
        TenantContext.TenantInfo cliente = Sessao.exigirPapel(Sessao.CLIENTE);
        Carrinho carrinho = carrinhoDAO.findByCliente(cliente.usuarioId());
        if (carrinho != null) {
            itemCarrinhoDAO.limparCarrinho(carrinho.getId());
        }
    }

    private CarrinhoResponse montar(Long idCarrinho) {
        List<ItemCarrinhoResponse> itens = itemCarrinhoDAO.listarPorCarrinho(idCarrinho).stream()
                .map(ItemCarrinhoResponse::de).toList();
        BigDecimal total = itens.stream().map(ItemCarrinhoResponse::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CarrinhoResponse(idCarrinho, itens, total);
    }

    // ---------- checkout e pedidos ----------

    public PedidoResponse checkout(String codigoCupom) {
        Sessao.exigirPapel(Sessao.CLIENTE);
        String cupom = codigoCupom == null || codigoCupom.isBlank() ? null : codigoCupom.trim();
        Pedido pedido = pedidoDAO.checkout(cupom);
        List<ItemPedido> itens = itemPedidoDAO.findByPedido(pedido.getId());
        List<Long> vendidos = itens.stream().map(ItemPedido::getIdProduto).toList();
        ouvintes.forEach(o -> o.aposCheckout(vendidos));
        return PedidoResponse.de(pedido, itens);
    }

    /**
     * Lista os pedidos visíveis ao usuário. O filtro por papel só escolhe a
     * consulta mais barata; o RLS de pedido aplicaria o mesmo recorte.
     */
    public List<PedidoResponse> listarPedidos() {
        TenantContext.TenantInfo usuario = Sessao.exigirAutenticado();
        List<Pedido> pedidos = switch (usuario.role()) {
            case Sessao.CLIENTE -> pedidoDAO.findByCliente(usuario.usuarioId());
            case Sessao.VENDEDOR -> pedidoDAO.findByVendedor(usuario.usuarioId());
            default -> pedidoDAO.findAll();
        };
        return pedidos.stream().map(p -> PedidoResponse.de(p, null)).toList();
    }

    public PedidoResponse detalharPedido(Long id) {
        Sessao.exigirAutenticado();
        Pedido pedido = obterPedido(id);
        return PedidoResponse.de(pedido, itemPedidoDAO.findByPedido(id));
    }

    public PedidoResponse cancelarPedido(Long id) {
        Sessao.exigirPapel(Sessao.CLIENTE, Sessao.ADMIN);
        Pedido pedido = obterPedido(id);
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            throw new ConflitoException("Pedido já está cancelado");
        }
        try {
            // Cancela e devolve o estoque na mesma transação (cancelar_pedido).
            pedidoDAO.cancelar(id);
        } catch (br.edu.ifpb.es.daw.dao.CheckoutException e) {
            throw new ConflitoException(e.getMessage());
        }
        List<Long> devolvidos = itemPedidoDAO.findByPedido(id).stream().map(ItemPedido::getIdProduto).toList();
        ouvintes.forEach(o -> o.aposCheckout(devolvidos));
        return detalharPedido(id);
    }

    /** Pedido que o RLS esconde e pedido inexistente dão a mesma resposta: 404. */
    Pedido obterPedido(Long id) {
        Pedido pedido = pedidoDAO.findById(id);
        if (pedido == null) {
            throw new NaoEncontradoException("Pedido não encontrado: " + id);
        }
        return pedido;
    }
}
