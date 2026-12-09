package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.DevolucaoRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.DevolucaoResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EnderecoRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EnderecoResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EntregaRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EntregaResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.PagamentoRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.PagamentoResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.StatusDevolucaoRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.StatusEntregaRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.StatusPagamentoRequest;
import br.edu.ifpb.es.daw.service.PosVendaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Pós-venda", description = "Endereço, pagamento, entrega e devolução")
public class PosVendaController {

    private final PosVendaService service;

    public PosVendaController(PosVendaService service) {
        this.service = service;
    }

    @GetMapping("/enderecos")
    @Operation(summary = "Endereços do cliente (ADMIN vê todos)")
    public List<EnderecoResponse> enderecos() {
        return service.listarEnderecos();
    }

    @PostMapping("/enderecos")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra endereço do cliente autenticado")
    public EnderecoResponse cadastrarEndereco(@RequestBody @Valid EnderecoRequest req) {
        return service.cadastrarEndereco(req);
    }

    @DeleteMapping("/enderecos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removerEndereco(@PathVariable Long id) {
        service.removerEndereco(id);
    }

    @PostMapping("/pedidos/{id}/pagamento")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Registra o pagamento do pedido como PENDENTE")
    public PagamentoResponse pagar(@PathVariable Long id, @RequestBody @Valid PagamentoRequest req) {
        return service.registrarPagamento(id, req.metodo());
    }

    @GetMapping("/pedidos/{id}/pagamento")
    @Operation(summary = "Pagamento do pedido (cliente dono ou ADMIN; vendedor não vê)")
    public PagamentoResponse pagamento(@PathVariable Long id) {
        return service.verPagamento(id);
    }

    @PatchMapping("/pagamentos/{id}")
    @Operation(summary = "Aprova ou recusa o pagamento (ADMIN)")
    public PagamentoResponse decidirPagamento(@PathVariable Long id, @RequestBody @Valid StatusPagamentoRequest req) {
        return service.atualizarStatusPagamento(id, req.status());
    }

    @PostMapping("/pedidos/{id}/entrega")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Registra a entrega (vendedor do pedido ou ADMIN)")
    public EntregaResponse registrarEntrega(@PathVariable Long id, @RequestBody @Valid EntregaRequest req) {
        return service.registrarEntrega(id, req);
    }

    @GetMapping("/pedidos/{id}/entrega")
    public EntregaResponse entrega(@PathVariable Long id) {
        return service.verEntrega(id);
    }

    @PatchMapping("/entregas/{id}")
    @Operation(summary = "Atualiza o status da entrega (vendedor do pedido ou ADMIN)")
    public EntregaResponse atualizarEntrega(@PathVariable Long id, @RequestBody @Valid StatusEntregaRequest req) {
        return service.atualizarStatusEntrega(id, req.status());
    }

    @PostMapping("/pedidos/{id}/devolucoes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Solicita devolução (cliente dono)")
    public DevolucaoResponse solicitarDevolucao(@PathVariable Long id, @RequestBody @Valid DevolucaoRequest req) {
        return service.solicitarDevolucao(id, req.motivo());
    }

    @GetMapping("/pedidos/{id}/devolucoes")
    public List<DevolucaoResponse> devolucoes(@PathVariable Long id) {
        return service.listarDevolucoes(id);
    }

    @PatchMapping("/devolucoes/{id}")
    @Operation(summary = "Aprova ou recusa a devolução (vendedor do pedido ou ADMIN)")
    public DevolucaoResponse decidirDevolucao(@PathVariable Long id, @RequestBody @Valid StatusDevolucaoRequest req) {
        return service.atualizarStatusDevolucao(id, req.status());
    }
}
