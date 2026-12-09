package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.AuthDTOs.CadastroClienteRequest;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.CadastroVendedorRequest;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.LoginResponse;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.UsuarioCriadoResponse;
import br.edu.ifpb.es.daw.dao.ClienteDAO;
import br.edu.ifpb.es.daw.dao.CredencialDAO;
import br.edu.ifpb.es.daw.dao.VendedorDAO;
import br.edu.ifpb.es.daw.dao.impl.ClienteDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.CredencialDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.VendedorDAOImpl;
import br.edu.ifpb.es.daw.entities.Cliente;
import br.edu.ifpb.es.daw.entities.Vendedor;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import br.edu.ifpb.es.daw.security.JwtService;
import br.edu.ifpb.es.daw.security.Senhas;
import br.edu.ifpb.es.daw.service.excecao.ConflitoException;
import br.edu.ifpb.es.daw.service.excecao.NaoAutenticadoException;
import org.springframework.stereotype.Service;

import java.sql.SQLException;

/**
 * Login e cadastro público (issue #37).
 *
 * O cadastro só cria CLIENTE ou VENDEDOR: não existe rota que crie ADMIN, e o
 * papel de cada cadastro é fixado pelo DAO, nunca lido do corpo.
 */
@Service
public class AuthService {

    /** Mesma mensagem para e-mail inexistente, senha errada e conta inativa. */
    static final String CREDENCIAIS_INVALIDAS = "E-mail ou senha inválidos";

    private final JwtService jwtService;
    private final CredencialDAO credencialDAO = new CredencialDAOImpl();
    private final ClienteDAO clienteDAO = new ClienteDAOImpl();
    private final VendedorDAO vendedorDAO = new VendedorDAOImpl();

    public AuthService(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    public LoginResponse login(String email, String senha) {
        CredencialDAO.Credencial credencial = JwtAuthenticationFilter.executeAnonymous(
                () -> credencialDAO.buscarPorEmail(email.trim()));
        if (credencial == null) {
            Senhas.gastarTempoEquivalente(senha);
            throw new NaoAutenticadoException(CREDENCIAIS_INVALIDAS);
        }
        if (!Senhas.confere(senha, credencial.senhaHash()) || !credencial.ativo()) {
            throw new NaoAutenticadoException(CREDENCIAIS_INVALIDAS);
        }
        JwtService.Token token = jwtService.emitir(credencial.id(), credencial.role());
        return new LoginResponse(token.valor(), "Bearer", token.expiraEm(), credencial.id(), credencial.role());
    }

    public UsuarioCriadoResponse cadastrarCliente(CadastroClienteRequest req) {
        Cliente cliente = new Cliente();
        cliente.setNome(req.nome().trim());
        cliente.setEmail(req.email().trim().toLowerCase());
        cliente.setSenhaHash(Senhas.hash(req.senha()));
        cliente.setTelefone(req.telefone());
        salvarAnonimo(() -> clienteDAO.save(cliente));
        return new UsuarioCriadoResponse(cliente.getId(), cliente.getNome(), cliente.getEmail(), cliente.getRole());
    }

    public UsuarioCriadoResponse cadastrarVendedor(CadastroVendedorRequest req) {
        Vendedor vendedor = new Vendedor();
        vendedor.setNome(req.nome().trim());
        vendedor.setEmail(req.email().trim().toLowerCase());
        vendedor.setSenhaHash(Senhas.hash(req.senha()));
        vendedor.setRazaoSocial(req.razaoSocial().trim());
        vendedor.setCnpjCpf(req.cnpjCpf().replaceAll("[^0-9]", ""));
        salvarAnonimo(() -> vendedorDAO.save(vendedor));
        return new UsuarioCriadoResponse(vendedor.getId(), vendedor.getNome(), vendedor.getEmail(),
                vendedor.getRole());
    }

    /**
     * O cadastro roda sempre como anônimo, mesmo que a requisição traga um
     * token: quem está logado não empresta a própria identidade à nova conta.
     */
    private void salvarAnonimo(Runnable acao) {
        try {
            JwtAuthenticationFilter.executeAnonymous(acao);
        } catch (RuntimeException e) {
            if (e.getCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new ConflitoException("E-mail ou documento já cadastrado");
            }
            throw e;
        }
    }
}
