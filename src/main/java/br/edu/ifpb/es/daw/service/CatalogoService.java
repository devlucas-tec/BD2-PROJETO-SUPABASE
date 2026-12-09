package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.CategoriaResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoCriacaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoEdicaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.cache.ProdutoCache;
import br.edu.ifpb.es.daw.cache.VitrineCache;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.CategoriaDAO;
import br.edu.ifpb.es.daw.dao.Pagina;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.impl.CategoriaDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.security.Sessao;
import br.edu.ifpb.es.daw.service.excecao.AcessoNegadoException;
import br.edu.ifpb.es.daw.service.excecao.ApiException;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.RequisicaoInvalidaException;
import br.edu.ifpb.es.daw.service.excecao.ServicoIndisponivelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Catálogo: categorias e produtos (issue #37).
 *
 * A leitura é pública (produto_select e categoria_select liberam todos). A
 * escrita fica com o vendedor dono ou o ADMIN, e quem decide é o RLS: o
 * serviço só traduz o "0 linhas" do banco para 403.
 *
 * Leituras com cache (issues #40 e #42):
 * - detalhe: cache-aside em produto:{id}, invalidado depois de cada escrita;
 * - vitrine: cópia recente por 60 s e reserva por 24 h, servida se o banco falhar.
 */
@Service
public class CatalogoService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 50;

    private static final Logger LOG = LoggerFactory.getLogger(CatalogoService.class);

    private final ProdutoDAO produtoDAO;
    private final CategoriaDAO categoriaDAO;
    private final ProdutoCache produtoCache;
    private final VitrineCache vitrineCache;
    private final ImagemService imagens;

    @Autowired
    public CatalogoService(ProdutoCache produtoCache, VitrineCache vitrineCache, ImagemService imagens) {
        this(new ProdutoDAOImpl(), new CategoriaDAOImpl(), produtoCache, vitrineCache, imagens);
    }

    CatalogoService(ProdutoDAO produtoDAO, CategoriaDAO categoriaDAO,
                    ProdutoCache produtoCache, VitrineCache vitrineCache, ImagemService imagens) {
        this.produtoDAO = produtoDAO;
        this.categoriaDAO = categoriaDAO;
        this.produtoCache = produtoCache;
        this.vitrineCache = vitrineCache;
        this.imagens = imagens;
    }

    public List<CategoriaResponse> listarCategorias() {
        return categoriaDAO.findAll().stream().map(CategoriaResponse::de).toList();
    }

    /**
     * Vitrine (issue #42), a parte AP da aplicação:
     * 1. cópia com menos de 60 s no cache: devolve sem ir ao banco;
     * 2. senão consulta o banco (tempos limite de 2 s) e renova a cópia;
     * 3. se o banco falhar: devolve a cópia reserva (até 24 h), marcada como
     *    desatualizada; sem cópia, 503, nunca uma lista vazia que pareça verdadeira.
     */
    public Consulta<Pagina<ProdutoResponse>> listarProdutos(Long idCategoria, Long idVendedor, int pagina,
                                                           int tamanho, ProdutoDAO.OrdemVitrine ordem) {
        if (pagina < 0) {
            throw new RequisicaoInvalidaException("page deve ser maior ou igual a 0");
        }
        if (tamanho < 1) {
            throw new RequisicaoInvalidaException("size deve ser maior que 0");
        }
        int limitado = Math.min(tamanho, TAMANHO_MAXIMO);
        String chave = VitrineCache.chave(idCategoria, idVendedor, pagina, limitado, ordem.name());

        Optional<VitrineCache.Copia> copia = vitrineCache.ler(chave);
        Instant agora = vitrineCache.agora();
        if (copia.isPresent() && copia.get().recente(agora)) {
            return Consulta.doCache(copia.get().pagina(), copia.get().idadeSegundos(agora));
        }
        try {
            Pagina<ProdutoResponse> doBanco = produtoDAO
                    .listarVitrine(idCategoria, idVendedor, pagina, limitado, ordem)
                    .map(ProdutoResponse::de);
            vitrineCache.guardar(chave, doBanco);
            return Consulta.doBanco(doBanco);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            if (copia.isPresent()) {
                LOG.warn("Banco falhou na vitrine; servindo cópia de {} s: {}",
                        copia.get().idadeSegundos(agora), causaRaiz(e));
                return Consulta.reserva(copia.get().pagina(), copia.get().idadeSegundos(agora));
            }
            LOG.warn("Banco falhou na vitrine e não há cópia reserva: {}", causaRaiz(e));
            throw new ServicoIndisponivelException(
                    "Vitrine indisponível: o banco não respondeu e não há cópia recente desta listagem");
        }
    }

    /**
     * Detalhe com cache-aside (issue #40). Produto inexistente vira 404 e não é
     * guardado. As imagens vão para o cache só com a chave; as URLs assinadas
     * (issue #41) são geradas aqui, a cada resposta, porque expiram.
     */
    public Consulta<ProdutoResponse> consultarProduto(Long id) {
        Optional<ProdutoResponse> emCache = produtoCache.buscar(id);
        if (emCache.isPresent()) {
            return Consulta.doCache(imagens.comUrls(emCache.get()), 0);
        }
        ProdutoResponse produto = doBanco(id);
        produtoCache.guardar(produto);
        return Consulta.doBanco(imagens.comUrls(produto));
    }

    /** Sempre do banco: usado depois de escritas, que precisam devolver o estado confirmado. */
    public ProdutoResponse buscarProduto(Long id) {
        return imagens.comUrls(doBanco(id));
    }

    private ProdutoResponse doBanco(Long id) {
        return ProdutoResponse.de(obter(id)).comImagens(imagens.metadados(id));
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
        // Um id novo não deveria ter cópia em cache, mas se o banco for recriado
        // as sequências recomeçam e uma cópia antiga com o mesmo id seria servida.
        produtoCache.invalidar(produto.getId());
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
        // O DAO já fez commit: agora a cópia em cache está velha.
        produtoCache.invalidar(id);
        return buscarProduto(id);
    }

    public void removerProduto(Long id) {
        Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        obter(id);
        List<String> arquivos = imagens.chavesDe(id);
        if (!produtoDAO.remover(id)) {
            throw new AcessoNegadoException("Somente o vendedor dono ou um ADMIN pode remover este produto");
        }
        produtoCache.invalidar(id);
        // Os metadados saíram em cascata com o produto; os arquivos saem do bucket depois do commit.
        imagens.apagarArquivos(arquivos);
    }

    private static String causaRaiz(Throwable e) {
        Throwable atual = e;
        while (atual.getCause() != null && atual.getCause() != atual) {
            atual = atual.getCause();
        }
        return atual.getClass().getSimpleName() + ": " + atual.getMessage();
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
