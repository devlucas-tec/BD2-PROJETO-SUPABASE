package br.edu.ifpb.es.daw.api.dto;

import br.edu.ifpb.es.daw.entities.Devolucao;
import br.edu.ifpb.es.daw.entities.Endereco;
import br.edu.ifpb.es.daw.entities.Entrega;
import br.edu.ifpb.es.daw.entities.MetodoPagamento;
import br.edu.ifpb.es.daw.entities.Pagamento;
import br.edu.ifpb.es.daw.entities.StatusDevolucao;
import br.edu.ifpb.es.daw.entities.StatusEntrega;
import br.edu.ifpb.es.daw.entities.StatusPagamento;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PosVendaDTOs {

    private PosVendaDTOs() {
    }

    public record EnderecoRequest(
            @NotBlank @Size(max = 255) String rua,
            @NotBlank @Size(max = 20) String numero,
            @Size(max = 255) String complemento,
            @NotBlank @Pattern(regexp = "\\d{5}-?\\d{3}") String cep,
            @NotBlank @Size(max = 120) String cidade,
            @NotBlank @Pattern(regexp = "[A-Z]{2}") String estado) {}

    public record EnderecoResponse(Long id, String rua, String numero, String complemento, String cep,
                                   String cidade, String estado, Long idCliente) {
        public static EnderecoResponse de(Endereco e) {
            return new EnderecoResponse(e.getId(), e.getRua(), e.getNumero(), e.getComplemento(), e.getCep(),
                    e.getCidade(), e.getEstado(), e.getIdCliente());
        }
    }

    public record PagamentoRequest(@NotNull MetodoPagamento metodo) {}

    public record StatusPagamentoRequest(@NotNull StatusPagamento status) {}

    public record PagamentoResponse(Long id, MetodoPagamento metodo, StatusPagamento status, BigDecimal valorPago,
                                    LocalDateTime dataPagamento, Long idPedido) {
        public static PagamentoResponse de(Pagamento p) {
            return new PagamentoResponse(p.getId(), p.getMetodo(), p.getStatus(), p.getValorPago(),
                    p.getDataPagamento(), p.getIdPedido());
        }
    }

    public record EntregaRequest(@NotBlank @Size(max = 120) String transportadora,
                                 @NotBlank @Size(max = 60) String codigoRastreamento,
                                 LocalDateTime dataEntregaPrevista) {}

    public record StatusEntregaRequest(@NotNull StatusEntrega status) {}

    public record EntregaResponse(Long id, String transportadora, String codigoRastreamento, StatusEntrega status,
                                  LocalDateTime dataEnvio, LocalDateTime dataEntregaPrevista, Long idPedido) {
        public static EntregaResponse de(Entrega e) {
            return new EntregaResponse(e.getId(), e.getTransportadora(), e.getCodigoRastreamento(),
                    e.getStatusEntrega(), e.getDataEnvio(), e.getDataEntregaPrevista(), e.getIdPedido());
        }
    }

    public record DevolucaoRequest(@NotBlank @Size(max = 500) String motivo) {}

    public record StatusDevolucaoRequest(@NotNull StatusDevolucao status) {}

    public record DevolucaoResponse(Long id, LocalDateTime dataDevolucao, String motivo, StatusDevolucao status,
                                    Long idPedido) {
        public static DevolucaoResponse de(Devolucao d) {
            return new DevolucaoResponse(d.getId(), d.getDataDevolucao(), d.getMotivo(), d.getStatus(),
                    d.getIdPedido());
        }
    }
}
