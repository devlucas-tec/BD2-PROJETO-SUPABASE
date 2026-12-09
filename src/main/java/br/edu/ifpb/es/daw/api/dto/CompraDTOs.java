package br.edu.ifpb.es.daw.api.dto;

import br.edu.ifpb.es.daw.entities.ItemCarrinho;
import br.edu.ifpb.es.daw.entities.ItemPedido;
import br.edu.ifpb.es.daw.entities.Pedido;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class CompraDTOs {

    private CompraDTOs() {
    }

    public record ItemCarrinhoRequest(@NotNull Long produtoId, @NotNull @Min(1) @Max(999) Integer quantidade) {}

    public record ItemCarrinhoResponse(Long produtoId, Integer quantidade, BigDecimal precoUnitario,
                                       BigDecimal subtotal) {
        public static ItemCarrinhoResponse de(ItemCarrinho i) {
            return new ItemCarrinhoResponse(i.getProdutoId(), i.getQuantidade(), i.getPrecoUnitario(),
                    i.getPrecoUnitario().multiply(BigDecimal.valueOf(i.getQuantidade())));
        }
    }

    public record CarrinhoResponse(Long id, List<ItemCarrinhoResponse> itens, BigDecimal total) {}

    public record CheckoutRequest(@Size(max = 50) String codigoCupom) {}

    public record ItemPedidoResponse(Long produtoId, Integer quantidade, BigDecimal precoUnitario) {
        public static ItemPedidoResponse de(ItemPedido i) {
            return new ItemPedidoResponse(i.getIdProduto(), i.getQuantidade(), i.getPrecoUnitario());
        }
    }

    public record PedidoResponse(Long id, LocalDateTime dataPedido, BigDecimal valorTotal, String status,
                                 Long idCliente, Long idCupom, List<ItemPedidoResponse> itens) {
        public static PedidoResponse de(Pedido p, List<ItemPedido> itens) {
            return new PedidoResponse(p.getId(), p.getDataPedido(), p.getValorTotal(), p.getStatus().name(),
                    p.getIdCliente(), p.getIdCupom(),
                    itens == null ? null : itens.stream().map(ItemPedidoResponse::de).toList());
        }
    }
}
