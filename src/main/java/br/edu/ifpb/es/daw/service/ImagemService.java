package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.EnvioImagemRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.EnvioImagemResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ImagemResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.cache.ProdutoCache;
import br.edu.ifpb.es.daw.context.TenantContext;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.ProdutoImagemDAO;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoImagemDAOImpl;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.entities.ProdutoImagem;
import br.edu.ifpb.es.daw.security.Sessao;
import br.edu.ifpb.es.daw.service.excecao.AcessoNegadoException;
import br.edu.ifpb.es.daw.service.excecao.ConflitoException;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.RegraDeNegocioException;
import br.edu.ifpb.es.daw.service.excecao.RequisicaoInvalidaException;
import br.edu.ifpb.es.daw.service.excecao.ServicoIndisponivelException;
import br.edu.ifpb.es.daw.storage.ObjectStorageService;
import br.edu.ifpb.es.daw.storage.ObjectStorageService.Metadados;
import br.edu.ifpb.es.daw.storage.ObjectStorageService.UrlAssinada;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Imagens de produto no object store (issue #41), com URLs pré-assinadas:
 *
 * <pre>
 * 1. pedirEnvio  -> chave produtos/{id}/{uuid}.{ext} e URL de PUT (10 min)
 * 2. o cliente envia o arquivo direto para o object store
 * 3. confirmar   -> HeadObject confere tipo e tamanho, os primeiros bytes
 *                   conferem o formato; inválido é apagado do bucket
 * 4. leitura     -> URL de GET (1 h) gerada a cada resposta
 * </pre>
 *
 * Quem pode escrever: o vendedor dono do produto ou ADMIN. A API confere
 * antes de assinar qualquer URL, e o RLS de produto_imagem confere de novo
 * ao gravar o metadado. As chaves S3 não passam pelo RLS do Storage, por
 * isso nenhuma URL é assinada sem essa conferência.
 */
@Service
public class ImagemService {

    public static final long TAMANHO_MAXIMO = 5L * 1024 * 1024;
    public static final int MAXIMO_POR_PRODUTO = 5;
    public static final Duration VALIDADE_ENVIO = Duration.ofMinutes(10);
    public static final Duration VALIDADE_LEITURA = Duration.ofHours(1);

    /** Tipos aceitos e a extensão usada na chave. */
    static final Map<String, String> TIPOS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp");

    private static final Logger LOG = LoggerFactory.getLogger(ImagemService.class);

    private final ObjectStorageService storage;
    private final ProdutoCache produtoCache;
    private final ProdutoDAO produtoDAO;
    private final ProdutoImagemDAO imagemDAO;

    @Autowired
    public ImagemService(ObjectStorageService storage, ProdutoCache produtoCache) {
        this(storage, produtoCache, new ProdutoDAOImpl(), new ProdutoImagemDAOImpl());
    }

    ImagemService(ObjectStorageService storage, ProdutoCache produtoCache,
                  ProdutoDAO produtoDAO, ProdutoImagemDAO imagemDAO) {
        this.storage = storage;
        this.produtoCache = produtoCache;
        this.produtoDAO = produtoDAO;
        this.imagemDAO = imagemDAO;
    }

    // ---------- envio ----------

    public EnvioImagemResponse pedirEnvio(Long idProduto, EnvioImagemRequest req) {
        exigirStorage();
        exigirDono(idProduto);
        String tipo = req.contentType().trim().toLowerCase();
        String extensao = TIPOS.get(tipo);
        if (extensao == null) {
            throw new RequisicaoInvalidaException("Tipo não aceito: use image/jpeg, image/png ou image/webp");
        }
        if (req.tamanhoBytes() > TAMANHO_MAXIMO) {
            throw new RequisicaoInvalidaException("Imagem acima de 5 MB");
        }
        if (imagemDAO.contarPorProduto(idProduto) >= MAXIMO_POR_PRODUTO) {
            throw new RegraDeNegocioException("O produto já tem " + MAXIMO_POR_PRODUTO + " imagens");
        }
        // A chave é gerada aqui; o nome do arquivo do usuário nunca entra nela.
        String chave = "produtos/" + idProduto + "/" + UUID.randomUUID() + "." + extensao;
        UrlAssinada url = storage.urlDeEnvio(chave, tipo, VALIDADE_ENVIO);
        return new EnvioImagemResponse(chave, url.url(), url.metodo(), url.cabecalhos(), url.expiraEm());
    }

    public ImagemResponse confirmar(Long idProduto, String chave) {
        exigirStorage();
        exigirDono(idProduto);
        Pattern formato = Pattern.compile("^produtos/" + idProduto
                + "/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)$");
        if (chave == null || !formato.matcher(chave).matches()) {
            throw new RequisicaoInvalidaException("Chave inválida para este produto");
        }
        Metadados meta = storage.metadados(chave).orElseThrow(() -> new RegraDeNegocioException(
                "Arquivo não encontrado: envie pela URL de upload antes de confirmar"));

        String problema = problemaNoArquivo(chave, meta);
        if (problema != null) {
            apagarArquivo(chave);
            throw new RegraDeNegocioException("Arquivo rejeitado e removido: " + problema);
        }
        if (imagemDAO.contarPorProduto(idProduto) >= MAXIMO_POR_PRODUTO) {
            apagarArquivo(chave);
            throw new RegraDeNegocioException("O produto já tem " + MAXIMO_POR_PRODUTO + " imagens");
        }

        ProdutoImagem imagem = new ProdutoImagem();
        imagem.setIdProduto(idProduto);
        imagem.setChave(chave);
        imagem.setContentType(meta.contentType().toLowerCase());
        imagem.setTamanhoBytes(meta.tamanhoBytes());
        try {
            imagemDAO.salvar(imagem);
        } catch (RuntimeException e) {
            if ("23505".equals(estadoSql(e))) {
                // Já confirmada antes: o arquivo é o da imagem registrada, não pode ser apagado.
                throw new ConflitoException("Esta imagem já foi confirmada");
            }
            // Limite atingido numa confirmação simultânea, RLS ou banco fora: não deixa órfão no bucket.
            apagarArquivo(chave);
            if ("23514".equals(estadoSql(e))) {
                throw new RegraDeNegocioException("O produto já tem " + MAXIMO_POR_PRODUTO + " imagens");
            }
            throw e;
        }
        produtoCache.invalidar(idProduto);
        return comUrl(ImagemResponse.de(imagem));
    }

    // ---------- leitura e remoção ----------

    /** Metadados sem URL: é o que pode ir para o cache. */
    public List<ImagemResponse> metadados(Long idProduto) {
        return imagemDAO.listarPorProduto(idProduto).stream().map(ImagemResponse::de).toList();
    }

    public List<ImagemResponse> listar(Long idProduto) {
        if (produtoDAO.findById(idProduto) == null) {
            throw new NaoEncontradoException("Produto não encontrado: " + idProduto);
        }
        return metadados(idProduto).stream().map(this::comUrl).toList();
    }

    /** Gera as URLs de leitura na hora da resposta. */
    public ProdutoResponse comUrls(ProdutoResponse produto) {
        if (produto.imagens() == null || produto.imagens().isEmpty()) {
            return produto;
        }
        return produto.comImagens(produto.imagens().stream().map(this::comUrl).toList());
    }

    public void remover(Long idProduto, Long idImagem) {
        exigirStorage();
        exigirDono(idProduto);
        ProdutoImagem imagem = imagemDAO.buscar(idImagem);
        if (imagem == null || !imagem.getIdProduto().equals(idProduto)) {
            throw new NaoEncontradoException("Imagem não encontrada: " + idImagem);
        }
        if (!imagemDAO.remover(idImagem)) {
            throw new AcessoNegadoException("Somente o vendedor dono ou um ADMIN pode remover esta imagem");
        }
        produtoCache.invalidar(idProduto);
        apagarArquivo(imagem.getChave());
    }

    public List<String> chavesDe(Long idProduto) {
        return imagemDAO.listarPorProduto(idProduto).stream().map(ProdutoImagem::getChave).toList();
    }

    /** Depois que o produto saiu do banco: remove os arquivos do bucket. */
    public void apagarArquivos(List<String> chaves) {
        if (chaves.isEmpty() || !storage.ativo()) {
            return;
        }
        try {
            storage.apagar(chaves);
        } catch (RuntimeException e) {
            LOG.warn("Produto removido, mas {} arquivo(s) ficaram no bucket: {}", chaves.size(),
                    e.getClass().getSimpleName());
        }
    }

    // ---------- apoio ----------

    private ImagemResponse comUrl(ImagemResponse imagem) {
        if (!storage.ativo()) {
            return imagem;
        }
        UrlAssinada url = storage.urlDeLeitura(imagem.chave(), VALIDADE_LEITURA);
        return imagem.comUrl(url.url(), url.expiraEm());
    }

    private String problemaNoArquivo(String chave, Metadados meta) {
        String tipo = meta.contentType() == null ? "" : meta.contentType().toLowerCase();
        String extensao = chave.substring(chave.lastIndexOf('.') + 1);
        if (!extensao.equals(TIPOS.get(tipo))) {
            return "tipo " + (tipo.isEmpty() ? "ausente" : tipo) + " não confere com o pedido";
        }
        if (meta.tamanhoBytes() <= 0) {
            return "arquivo vazio";
        }
        if (meta.tamanhoBytes() > TAMANHO_MAXIMO) {
            return "arquivo acima de 5 MB";
        }
        if (!assinaturaConfere(tipo, storage.lerInicio(chave, 12))) {
            return "o conteúdo não é " + tipo;
        }
        return null;
    }

    /** Assinatura dos primeiros bytes de cada formato: o Content-Type sozinho é só uma declaração. */
    static boolean assinaturaConfere(String tipo, byte[] b) {
        return switch (tipo) {
            case "image/jpeg" -> b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8
                    && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> b.length >= 8 && Arrays.equals(Arrays.copyOf(b, 8),
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
            case "image/webp" -> b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            default -> false;
        };
    }

    private void apagarArquivo(String chave) {
        try {
            storage.apagar(chave);
        } catch (RuntimeException e) {
            LOG.warn("Não foi possível remover {} do bucket: {}", chave, e.getClass().getSimpleName());
        }
    }

    private Produto exigirDono(Long idProduto) {
        TenantContext.TenantInfo usuario = Sessao.exigirPapel(Sessao.VENDEDOR, Sessao.ADMIN);
        Produto produto = produtoDAO.findById(idProduto);
        if (produto == null) {
            throw new NaoEncontradoException("Produto não encontrado: " + idProduto);
        }
        if (!Sessao.ADMIN.equals(usuario.role()) && !produto.getIdVendedor().equals(usuario.usuarioId())) {
            throw new AcessoNegadoException("Somente o vendedor dono ou um ADMIN altera as imagens deste produto");
        }
        return produto;
    }

    private void exigirStorage() {
        if (!storage.ativo()) {
            throw new ServicoIndisponivelException("Armazenamento de imagens não configurado no servidor");
        }
    }

    private static String estadoSql(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
