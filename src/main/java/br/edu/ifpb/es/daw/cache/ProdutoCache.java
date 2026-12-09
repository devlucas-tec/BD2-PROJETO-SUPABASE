package br.edu.ifpb.es.daw.cache;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.service.CompraService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Cache-aside do detalhe de produto (issue #40), escrito à mão para deixar o
 * padrão visível:
 *
 * <pre>
 * Leitura: buscar(id) no Redis -> HIT: devolve
 *                              -> MISS: banco, guardar(produto), devolve
 * Escrita: grava no banco -> commit -> invalidar(id)
 * </pre>
 *
 * Só guarda produto, que tem leitura pública no RLS: o cache não passa pelo
 * RLS, então nunca pode guardar dado de um usuário específico. Produto
 * inexistente não é guardado. O checkout continua validando estoque e preço
 * no banco; este cache só serve a vitrine.
 *
 * O preço passa pelo JSON como número decimal e volta como BigDecimal com a
 * mesma escala, sem passar por double.
 */
@Component
public class ProdutoCache implements CompraService.PosCheckoutListener {

    public static final Duration VALIDADE = Duration.ofMinutes(10);
    private static final Logger LOG = LoggerFactory.getLogger(ProdutoCache.class);

    private final ArmazemCache armazem;
    private final ObjectMapper json;

    public ProdutoCache(ArmazemCache armazem, ObjectMapper json) {
        this.armazem = armazem;
        this.json = json;
    }

    public static String chave(Long id) {
        return "produto:" + id;
    }

    public Optional<ProdutoResponse> buscar(Long id) {
        return armazem.ler(chave(id)).flatMap(texto -> {
            try {
                return Optional.of(json.readValue(texto, ProdutoResponse.class));
            } catch (JsonProcessingException e) {
                // Formato antigo ou corrompido: descarta e trata como MISS.
                LOG.warn("Entrada inválida em {}: {}", chave(id), e.getOriginalMessage());
                armazem.apagar(chave(id));
                return Optional.empty();
            }
        });
    }

    public void guardar(ProdutoResponse produto) {
        if (produto == null || produto.id() == null) {
            return;
        }
        try {
            // URLs assinadas expiram: nunca vão para o cache, só as chaves das imagens.
            armazem.gravar(chave(produto.id()), json.writeValueAsString(produto.semUrls()), VALIDADE);
        } catch (JsonProcessingException e) {
            LOG.warn("Não foi possível serializar o produto {}: {}", produto.id(), e.getOriginalMessage());
        }
    }

    /** Chamar depois do commit da escrita. */
    public void invalidar(Long... ids) {
        armazem.apagar(java.util.Arrays.stream(ids).map(ProdutoCache::chave).toArray(String[]::new));
    }

    /** Checkout e cancelamento mudaram o estoque destes produtos: a próxima leitura é MISS. */
    @Override
    public void aposCheckout(List<Long> idsProdutos) {
        if (!idsProdutos.isEmpty()) {
            invalidar(idsProdutos.toArray(Long[]::new));
        }
    }
}
