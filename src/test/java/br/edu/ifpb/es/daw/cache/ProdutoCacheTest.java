package br.edu.ifpb.es.daw.cache;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.CategoriaResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #40: formato da entrada em cache e invalidação. */
class ProdutoCacheTest {

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final ArmazemEmMemoria armazem = new ArmazemEmMemoria();
    private final ProdutoCache cache = new ProdutoCache(armazem, json);

    static ProdutoResponse produto(long id, String preco) {
        return new ProdutoResponse(id, "Produto " + id, "desc", new BigDecimal(preco), 7, 3L,
                new CategoriaResponse(2L, "Cat", null), 4L,
                LocalDateTime.of(2026, 1, 2, 3, 4, 5), LocalDateTime.of(2026, 1, 2, 3, 4, 6), null);
    }

    @Test
    @DisplayName("preço volta exato, com a mesma escala, depois de passar pelo JSON")
    void precoExato() {
        cache.guardar(produto(1, "0.10"));
        cache.guardar(produto(2, "129.90"));
        cache.guardar(produto(3, "99999999.99"));

        assertEquals(new BigDecimal("0.10"), cache.buscar(1L).orElseThrow().preco());
        assertEquals(new BigDecimal("129.90"), cache.buscar(2L).orElseThrow().preco());
        assertEquals(new BigDecimal("99999999.99"), cache.buscar(3L).orElseThrow().preco());
        assertEquals(produto(2, "129.90"), cache.buscar(2L).orElseThrow());
    }

    @Test
    @DisplayName("chave produto:{id} com validade de 10 minutos")
    void chaveEValidade() {
        cache.guardar(produto(42, "10.00"));
        assertTrue(armazem.dados.containsKey("produto:42"));
        assertEquals(ProdutoCache.VALIDADE, armazem.validades.get("produto:42"));
        assertEquals(600, ProdutoCache.VALIDADE.toSeconds());
    }

    @Test
    @DisplayName("invalidar e aposCheckout apagam as chaves dos produtos")
    void invalidacao() {
        cache.guardar(produto(1, "1.00"));
        cache.guardar(produto(2, "2.00"));
        cache.guardar(produto(3, "3.00"));

        cache.invalidar(1L);
        cache.aposCheckout(List.of(2L));

        assertFalse(cache.buscar(1L).isPresent());
        assertFalse(cache.buscar(2L).isPresent());
        assertTrue(cache.buscar(3L).isPresent());
    }

    @Test
    @DisplayName("URL assinada de imagem nunca vai para o cache, só a chave")
    void semUrlNoCache() {
        var imagem = new br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ImagemResponse(1L, "produtos/5/a.png",
                "image/png", 10L, "https://s3.exemplo/assinada?X-Amz-Signature=abc", java.time.Instant.now());
        cache.guardar(produto(5, "1.00").comImagens(List.of(imagem)));

        assertFalse(armazem.dados.get("produto:5").contains("X-Amz-Signature"));
        var lido = cache.buscar(5L).orElseThrow().imagens().get(0);
        assertEquals("produtos/5/a.png", lido.chave());
        assertEquals(null, lido.url());
    }

    @Test
    @DisplayName("entrada corrompida vira MISS e é apagada")
    void entradaCorrompida() {
        armazem.dados.put("produto:9", "{nao-e-json");
        assertFalse(cache.buscar(9L).isPresent());
        assertFalse(armazem.dados.containsKey("produto:9"));
    }
}
