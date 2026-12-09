package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.CompraDTOs.CarrinhoResponse;
import br.edu.ifpb.es.daw.api.dto.CompraDTOs.CheckoutRequest;
import br.edu.ifpb.es.daw.api.dto.CompraDTOs.ItemCarrinhoRequest;
import br.edu.ifpb.es.daw.api.dto.CompraDTOs.PedidoResponse;
import br.edu.ifpb.es.daw.service.CompraService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Compra", description = "Carrinho do cliente, checkout transacional e pedidos")
public class CompraController {

    private final CompraService service;

    public CompraController(CompraService service) {
        this.service = service;
    }

    @GetMapping("/carrinho")
    @Operation(summary = "Carrinho do cliente autenticado")
    public CarrinhoResponse carrinho() {
        return service.verCarrinho();
    }

    @PostMapping("/carrinho/itens")
    @Operation(summary = "Adiciona produto ao carrinho (soma se já estiver lá)")
    public CarrinhoResponse adicionar(@RequestBody @Valid ItemCarrinhoRequest req) {
        return service.adicionarItem(req.produtoId(), req.quantidade());
    }

    @DeleteMapping("/carrinho/itens/{produtoId}")
    @Operation(summary = "Remove um produto do carrinho")
    public CarrinhoResponse remover(@PathVariable Long produtoId) {
        return service.removerItem(produtoId);
    }

    @DeleteMapping("/carrinho")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Esvazia o carrinho")
    public void esvaziar() {
        service.esvaziarCarrinho();
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Fecha a compra: pedido, itens, baixa de estoque e limpeza do carrinho em uma transação")
    public PedidoResponse checkout(@RequestBody(required = false) @Valid CheckoutRequest req) {
        return service.checkout(req == null ? null : req.codigoCupom());
    }

    @GetMapping("/pedidos")
    @Operation(summary = "Pedidos visíveis ao usuário (cliente: os seus; vendedor: com produtos dele; admin: todos)")
    public List<PedidoResponse> pedidos() {
        return service.listarPedidos();
    }

    @GetMapping("/pedidos/{id}")
    @Operation(summary = "Detalhe do pedido com itens")
    public PedidoResponse pedido(@PathVariable Long id) {
        return service.detalharPedido(id);
    }

    @PostMapping("/pedidos/{id}/cancelar")
    @Operation(summary = "Cancela o pedido (cliente dono ou ADMIN)")
    public PedidoResponse cancelar(@PathVariable Long id) {
        return service.cancelarPedido(id);
    }
}
