package br.edu.ifpb.es.daw.api.dto;

import br.edu.ifpb.es.daw.entities.Categoria;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.entities.ProdutoImagem;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class CatalogoDTOs {

    private CatalogoDTOs() {
    }

    public record CategoriaResponse(Long id, String nome, String descricao) {
        public static CategoriaResponse de(Categoria c) {
            return c == null ? null : new CategoriaResponse(c.getId(), c.getNome(), c.getDescricao());
        }
    }

    /**
     * Dados públicos do produto. É também o que vai para o cache: nada aqui
     * depende de quem está consultando. As imagens vão para o cache só com a
     * chave; a URL assinada expira e é gerada a cada resposta (issue #41).
     */
    public record ProdutoResponse(Long id, String nome, String descricao, BigDecimal preco, Integer estoque,
                                  Long idVendedor, CategoriaResponse categoria, Long versao,
                                  LocalDateTime dataCadastro, LocalDateTime dataAtualizacao,
                                  List<ImagemResponse> imagens) {
        public static ProdutoResponse de(Produto p) {
            return new ProdutoResponse(p.getId(), p.getNome(), p.getDescricao(), p.getPreco(), p.getEstoque(),
                    p.getIdVendedor(), CategoriaResponse.de(p.getCategoria()), p.getVersao(),
                    p.getDataCadastro(), p.getDataAtualizacao(), null);
        }

        public ProdutoResponse comImagens(List<ImagemResponse> novas) {
            return new ProdutoResponse(id, nome, descricao, preco, estoque, idVendedor, categoria, versao,
                    dataCadastro, dataAtualizacao, novas);
        }

        /** Cópia sem nenhuma URL assinada: é o que pode ir para o cache. */
        public ProdutoResponse semUrls() {
            return imagens == null ? this : comImagens(imagens.stream().map(ImagemResponse::semUrl).toList());
        }
    }

    /** Imagem de produto: metadados conferidos no envio e a URL temporária de leitura. */
    public record ImagemResponse(Long id, String chave, String contentType, Long tamanhoBytes,
                                 String url, Instant urlExpiraEm) {
        public static ImagemResponse de(ProdutoImagem i) {
            return new ImagemResponse(i.getId(), i.getChave(), i.getContentType(), i.getTamanhoBytes(), null, null);
        }

        public ImagemResponse comUrl(String novaUrl, Instant expiraEm) {
            return new ImagemResponse(id, chave, contentType, tamanhoBytes, novaUrl, expiraEm);
        }

        public ImagemResponse semUrl() {
            return comUrl(null, null);
        }
    }

    /** Pedido de URL de envio: o tipo e o tamanho que o cliente pretende mandar. */
    public record EnvioImagemRequest(@NotBlank @Size(max = 50) String contentType,
                                     @NotNull @Min(1) Long tamanhoBytes) {}

    /** URL de PUT temporária e a chave a confirmar depois do envio. */
    public record EnvioImagemResponse(String chave, String url, String metodo, Map<String, String> cabecalhos,
                                      Instant expiraEm) {}

    public record ConfirmacaoImagemRequest(@NotBlank @Size(max = 300) String chave) {}

    /** Criação de produto. O vendedor dono vem do token; só o ADMIN informa idVendedor. */
    public record ProdutoCriacaoRequest(
            @NotBlank @Size(max = 255) String nome,
            @Size(max = 2000) String descricao,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal preco,
            @NotNull @Min(0) Integer estoque,
            @NotNull Long idCategoria,
            Long idVendedor) {}

    /**
     * Edição de produto com bloqueio otimista (issue #39): versao é a versão
     * que o cliente leu em GET /produtos/{id}. Se ela não for mais a atual, a
     * resposta é 409 e nada é gravado.
     */
    public record ProdutoEdicaoRequest(
            @NotBlank @Size(max = 255) String nome,
            @Size(max = 2000) String descricao,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal preco,
            @NotNull @Min(0) Integer estoque,
            @NotNull Long idCategoria,
            @NotNull(message = "informe a versão lida do produto") @Min(0) Long versao) {}
}
