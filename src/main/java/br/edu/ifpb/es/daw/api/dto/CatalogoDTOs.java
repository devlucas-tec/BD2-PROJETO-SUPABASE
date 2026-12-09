package br.edu.ifpb.es.daw.api.dto;

import br.edu.ifpb.es.daw.entities.Categoria;
import br.edu.ifpb.es.daw.entities.Produto;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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
     * depende de quem está consultando.
     */
    public record ProdutoResponse(Long id, String nome, String descricao, BigDecimal preco, Integer estoque,
                                  Long idVendedor, CategoriaResponse categoria, Long versao,
                                  LocalDateTime dataCadastro, LocalDateTime dataAtualizacao) {
        public static ProdutoResponse de(Produto p) {
            return new ProdutoResponse(p.getId(), p.getNome(), p.getDescricao(), p.getPreco(), p.getEstoque(),
                    p.getIdVendedor(), CategoriaResponse.de(p.getCategoria()), p.getVersao(),
                    p.getDataCadastro(), p.getDataAtualizacao());
        }
    }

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
