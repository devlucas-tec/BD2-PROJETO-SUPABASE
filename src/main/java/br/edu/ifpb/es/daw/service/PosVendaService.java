package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.DevolucaoResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EnderecoRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EnderecoResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EntregaRequest;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.EntregaResponse;
import br.edu.ifpb.es.daw.api.dto.PosVendaDTOs.PagamentoResponse;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.DevolucaoDAO;
import br.edu.ifpb.es.daw.dao.EnderecoDAO;
import br.edu.ifpb.es.daw.dao.EntregaDAO;
import br.edu.ifpb.es.daw.dao.PagamentoDAO;
import br.edu.ifpb.es.daw.dao.PedidoDAO;
import br.edu.ifpb.es.daw.dao.impl.DevolucaoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.EnderecoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.EntregaDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.PagamentoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.PedidoDAOImpl;
import br.edu.ifpb.es.daw.entities.Devolucao;
import br.edu.ifpb.es.daw.entities.Endereco;
import br.edu.ifpb.es.daw.entities.Entrega;
import br.edu.ifpb.es.daw.entities.MetodoPagamento;
import br.edu.ifpb.es.daw.entities.Pagamento;
import br.edu.ifpb.es.daw.entities.Pedido;
import br.edu.ifpb.es.daw.entities.StatusDevolucao;
import br.edu.ifpb.es.daw.entities.StatusEntrega;
import br.edu.ifpb.es.daw.entities.StatusPagamento;
import br.edu.ifpb.es.daw.entities.StatusPedido;
import br.edu.ifpb.es.daw.security.Sessao;
import br.edu.ifpb.es.daw.service.excecao.AcessoNegadoException;
import br.edu.ifpb.es.daw.service.excecao.ConflitoException;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.RegraDeNegocioException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Endereço, pagamento, entrega e devolução (issue #37).
 *
 * Regra geral: registro que o RLS esconde e registro inexistente respondem
 * 404, para não revelar que o dado existe. Escrita recusada sobre um dado
 * visível responde 403.
 */
@Service
public class PosVendaService {

    private final EnderecoDAO enderecoDAO = new EnderecoDAOImpl();
    private final PagamentoDAO pagamentoDAO = new PagamentoDAOImpl();
    private final EntregaDAO entregaDAO = new EntregaDAOImpl();
    private final DevolucaoDAO devolucaoDAO = new DevolucaoDAOImpl();
    private final PedidoDAO pedidoDAO = new PedidoDAOImpl();

    // ---------- endereço ----------

    public List<EnderecoResponse> listarEnderecos() {
        TenantContext.TenantInfo usuario = Sessao.exigirPapel(Sessao.CLIENTE, Sessao.ADMIN);
        List<Endereco> enderecos = Sessao.ADMIN.equals(usuario.role())
                ? enderecoDAO.findAll()
                : enderecoDAO.findByCliente(usuario.usuarioId());
        return enderecos.stream().map(EnderecoResponse::de).toList();
    }

    public EnderecoResponse cadastrarEndereco(EnderecoRequest req) {
        TenantContext.TenantInfo cliente = Sessao.exigirPapel(Sessao.CLIENTE);
        Endereco endereco = new Endereco();
        endereco.setRua(req.rua());
        endereco.setNumero(req.numero());
        endereco.setComplemento(req.complemento());
        endereco.setCep(req.cep());
        endereco.setCidade(req.cidade());
        endereco.setEstado(req.estado());
        endereco.setIdCliente(cliente.usuarioId());
        enderecoDAO.save(endereco);
        return EnderecoResponse.de(endereco);
    }

    public void removerEndereco(Long id) {
        Sessao.exigirPapel(Sessao.CLIENTE, Sessao.ADMIN);
        Endereco endereco = enderecoDAO.findById(id);
        if (endereco == null) {
            throw new NaoEncontradoException("Endereço não encontrado: " + id);
        }
        enderecoDAO.delete(endereco);
    }

    // ---------- pagamento ----------

    public PagamentoResponse registrarPagamento(Long idPedido, MetodoPagamento metodo) {
        Sessao.exigirPapel(Sessao.CLIENTE, Sessao.ADMIN);
        Pedido pedido = obterPedido(idPedido);
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            throw new RegraDeNegocioException("Pedido cancelado não aceita pagamento");
        }
        if (pagamentoDAO.findByPedido(idPedido) != null) {
            throw new ConflitoException("O pedido já tem pagamento registrado");
        }
        Pagamento pagamento = new Pagamento();
        pagamento.setIdPedido(idPedido);
        pagamento.setMetodo(metodo);
        pagamento.setStatus(StatusPagamento.PENDENTE);
        pagamento.setValorPago(pedido.getValorTotal());
        pagamento.setDataPagamento(LocalDateTime.now());
        pagamentoDAO.save(pagamento);
        return PagamentoResponse.de(pagamento);
    }

    public PagamentoResponse verPagamento(Long idPedido) {
        Sessao.exigirAutenticado();
        Pagamento pagamento = pagamentoDAO.findByPedido(idPedido);
        if (pagamento == null) {
            throw new NaoEncontradoException("Pagamento não encontrado para o pedido " + idPedido);
        }
        return PagamentoResponse.de(pagamento);
    }

    public PagamentoResponse atualizarStatusPagamento(Long idPagamento, StatusPagamento status) {
        Sessao.exigirPapel(Sessao.ADMIN);
        if (!pagamentoDAO.atualizarStatus(idPagamento, status)) {
            throw new NaoEncontradoException("Pagamento não encontrado: " + idPagamento);
        }
        return PagamentoResponse.de(pagamentoDAO.findById(idPagamento));
    }

    // ---------- entrega ----------

    public EntregaResponse registrarEntrega(Long idPedido, EntregaRequest req) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        obterPedido(idPedido);
        if (entregaDAO.findByPedido(idPedido) != null) {
            throw new ConflitoException("O pedido já tem entrega registrada");
        }
        Entrega entrega = new Entrega();
        entrega.setIdPedido(idPedido);
        entrega.setTransportadora(req.transportadora());
        entrega.setCodigoRastreamento(req.codigoRastreamento());
        entrega.setStatusEntrega(StatusEntrega.EMBALADO);
        entrega.setDataEnvio(LocalDateTime.now());
        entrega.setDataEntregaPrevista(req.dataEntregaPrevista());
        entregaDAO.save(entrega);
        return EntregaResponse.de(entrega);
    }

    public EntregaResponse verEntrega(Long idPedido) {
        Sessao.exigirAutenticado();
        Entrega entrega = entregaDAO.findByPedido(idPedido);
        if (entrega == null) {
            throw new NaoEncontradoException("Entrega não encontrada para o pedido " + idPedido);
        }
        return EntregaResponse.de(entrega);
    }

    public EntregaResponse atualizarStatusEntrega(Long idEntrega, StatusEntrega status) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        Entrega entrega = entregaDAO.findById(idEntrega);
        if (entrega == null) {
            throw new NaoEncontradoException("Entrega não encontrada: " + idEntrega);
        }
        if (!entregaDAO.atualizarStatus(idEntrega, status)) {
            throw new AcessoNegadoException("Somente o vendedor do pedido ou um ADMIN pode alterar a entrega");
        }
        return EntregaResponse.de(entregaDAO.findById(idEntrega));
    }

    // ---------- devolução ----------

    public DevolucaoResponse solicitarDevolucao(Long idPedido, String motivo) {
        Sessao.exigirPapel(Sessao.CLIENTE);
        Pedido pedido = obterPedido(idPedido);
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            throw new RegraDeNegocioException("Pedido cancelado não aceita devolução");
        }
        Devolucao devolucao = new Devolucao();
        devolucao.setIdPedido(idPedido);
        devolucao.setMotivo(motivo);
        devolucao.setStatus(StatusDevolucao.SOLICITADA);
        devolucao.setDataDevolucao(LocalDateTime.now());
        devolucaoDAO.save(devolucao);
        return DevolucaoResponse.de(devolucao);
    }

    public List<DevolucaoResponse> listarDevolucoes(Long idPedido) {
        Sessao.exigirAutenticado();
        obterPedido(idPedido);
        return devolucaoDAO.findByPedido(idPedido).stream().map(DevolucaoResponse::de).toList();
    }

    public DevolucaoResponse atualizarStatusDevolucao(Long idDevolucao, StatusDevolucao status) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        Devolucao devolucao = devolucaoDAO.findById(idDevolucao);
        if (devolucao == null) {
            throw new NaoEncontradoException("Devolução não encontrada: " + idDevolucao);
        }
        if (!devolucaoDAO.atualizarStatus(idDevolucao, status)) {
            throw new AcessoNegadoException("Somente o vendedor do pedido ou um ADMIN pode decidir a devolução");
        }
        return DevolucaoResponse.de(devolucaoDAO.findById(idDevolucao));
    }

    private Pedido obterPedido(Long idPedido) {
        Pedido pedido = pedidoDAO.findById(idPedido);
        if (pedido == null) {
            throw new NaoEncontradoException("Pedido não encontrado: " + idPedido);
        }
        return pedido;
    }
}
