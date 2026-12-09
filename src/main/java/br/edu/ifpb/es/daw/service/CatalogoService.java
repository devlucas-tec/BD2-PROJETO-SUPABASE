package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.CategoriaResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoCriacaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoEdicaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.CategoriaDAO;
import br.edu.ifpb.es.daw.dao.Pagina;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.impl.CategoriaDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.security.Sessao;
import br.edu.ifpb.es.daw.service.excecao.AcessoNegadoException;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.RequisicaoInvalidaException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Catálogo: categorias e produtos (issue #37).
 *
 * A leitura é pública (produto_select e categoria_select liberam todos). A
 * escrita fica com o vendedor dono ou o ADMIN, e quem decide é o RLS: o
 * serviço só traduz o "0 linhas" do banco para 403.
 */
@Service
public class CatalogoService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 50;

    private final ProdutoDAO produtoDAO;
    private final CategoriaDAO categoriaDAO;

    public CatalogoService() {
        this(new ProdutoDAOImpl(), new CategoriaDAOImpl());
    }

    CatalogoService(ProdutoDAO produtoDAO, CategoriaDAO categoriaDAO) {
        this.produtoDAO = produtoDAO;
        this.categoriaDAO = categoriaDAO;
    }

    public List<CategoriaResponse> listarCategorias() {
        return categoriaDAO.findAll().stream().map(CategoriaResponse::de).toList();
    }

    public Pagina<ProdutoResponse> listarProdutos(Long idCategoria, Long idVendedor, int pagina, int tamanho) {
        if (pagina < 0) {
            throw new RequisicaoInvalidaException("page deve ser maior ou igual a 0");
        }
        if (tamanho < 1) {
            throw new RequisicaoInvalidaException("size deve ser maior que 0");
        }
        int limitado = Math.min(tamanho, TAMANHO_MAXIMO);
        return produtoDAO.listarVitrine(idCategoria, idVendedor, pagina, limitado).map(ProdutoResponse::de);
    }

    public ProdutoResponse buscarProduto(Long id) {
        return ProdutoResponse.de(obter(id));
    }

    public ProdutoResponse criarProduto(ProdutoCriacaoRequest req) {
        TenantContext.TenantInfo usuario = Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        Long idVendedor;
        if (Sessao.ADMIN.equals(usuario.role())) {
            if (req.idVendedor() == null) {
                throw new RequisicaoInvalidaException("Informe idVendedor ao cadastrar produto como ADMIN");
            }
            idVendedor = req.idVendedor();
        } else {
            // Vendedor só cadastra na própria loja: o idVendedor do corpo é ignorado.
            idVendedor = usuario.usuarioId();
        }
        exigirCategoria(req.idCategoria());

        Produto produto = new Produto();
        produto.setNome(req.nome().trim());
        produto.setDescricao(req.descricao());
        produto.setPreco(req.preco());
        produto.setEstoque(req.estoque());
        produto.setIdCategoria(req.idCategoria());
        produto.setIdVendedor(idVendedor);
        produtoDAO.save(produto);
        return buscarProduto(produto.getId());
    }

    public ProdutoResponse editarProduto(Long id, ProdutoEdicaoRequest req) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        Produto produto = obter(id);
        exigirCategoria(req.idCategoria());
        produto.setNome(req.nome().trim());
        produto.setDescricao(req.descricao());
        produto.setPreco(req.preco());
        produto.setEstoque(req.estoque());
        produto.setIdCategoria(req.idCategoria());
        // Bloqueio otimista (issue #39): ConflitoDeVersaoException vira 409.
        switch (produtoDAO.atualizar(produto, req.versao())) {
            case INEXISTENTE -> throw new NaoEncontradoException("Produto não encontrado: " + id);
            case NEGADO -> throw new AcessoNegadoException(
                    "Somente o vendedor dono ou um ADMIN pode editar este produto");
            case ATUALIZADO -> { }
        }
        return buscarProduto(id);
    }

    public void removerProduto(Long id) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        obter(id);
        if (!produtoDAO.remover(id)) {
            throw new AcessoNegadoException("Somente o vendedor dono ou um ADMIN pode remover este produto");
        }
    }

    private Produto obter(Long id) {
        Produto produto = produtoDAO.findById(id);
        if (produto == null) {
            throw new NaoEncontradoException("Produto não encontrado: " + id);
        }
        return produto;
    }

    private void exigirCategoria(Long idCategoria) {
        if (categoriaDAO.findById(idCategoria) == null) {
            throw new RequisicaoInvalidaException("Categoria inexistente: " + idCategoria);
        }
    }
}
