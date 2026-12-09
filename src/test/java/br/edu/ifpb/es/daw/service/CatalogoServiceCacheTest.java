package br.edu.ifpb.es.daw.service;

import br.edu.ifpb.es.daw.cache.ArmazemEmMemoria;
import br.edu.ifpb.es.daw.cache.ProdutoCache;
import br.edu.ifpb.es.daw.cache.VitrineCache;
import br.edu.ifpb.es.daw.dao.CategoriaDAO;
import br.edu.ifpb.es.daw.dao.Pagina;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.ProdutoDAO.OrdemVitrine;
import br.edu.ifpb.es.daw.entities.Categoria;
import br.edu.ifpb.es.daw.entities.Produto;
import br.edu.ifpb.es.daw.service.excecao.NaoEncontradoException;
import br.edu.ifpb.es.daw.service.excecao.ServicoIndisponivelException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Issues #40 e #42: decisões de cache do CatalogoService, sem banco nem Redis. */
class CatalogoServiceCacheTest {

    /** Relógio que o teste avança. */
    static class RelogioManual extends Clock {
        Instant agora = Instant.parse("2026-01-01T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }

        void avancar(Duration d) {
            agora = agora.plus(d);
        }
    }

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private ArmazemEmMemoria armazem;
    private RelogioManual relogio;
    private ProdutoDAO produtoDAO;
    private CatalogoService service;

    @BeforeEach
    void montar() {
        armazem = new ArmazemEmMemoria();
        relogio = new RelogioManual();
        produtoDAO = mock(ProdutoDAO.class);
        ProdutoCache produtoCache = new ProdutoCache(armazem, json);
        br.edu.ifpb.es.daw.storage.ObjectStorageService semStorage =
                new br.edu.ifpb.es.daw.storage.S3ObjectStorageService(null, null, null, null, null);
        br.edu.ifpb.es.daw.dao.ProdutoImagemDAO imagemDAO = mock(br.edu.ifpb.es.daw.dao.ProdutoImagemDAO.class);
        ImagemService imagens = new ImagemService(semStorage, produtoCache, produtoDAO, imagemDAO);
        service = new CatalogoService(produtoDAO, mock(CategoriaDAO.class),
                produtoCache, new VitrineCache(armazem, json, relogio), imagens);
    }

    private static Produto produto(long id, String preco) {
        Categoria c = new Categoria();
        c.setId(1L);
        c.setNome("Cat");
        Produto p = new Produto();
        p.setId(id);
        p.setNome("P" + id);
        p.setPreco(new BigDecimal(preco));
        p.setEstoque(5);
        p.setIdVendedor(9L);
        p.setIdCategoria(1L);
        p.setCategoria(c);
        p.setVersao(0L);
        return p;
    }

    private static Pagina<Produto> pagina(String preco) {
        return new Pagina<>(List.of(produto(1, preco)), 0, 20, 1);
    }

    private static RuntimeException bancoFora() {
        return new RuntimeException("Erro na transação",
                new SQLException("Connection refused", "08001"));
    }

    // ---------- detalhe (#40) ----------

    @Test
    @DisplayName("detalhe: MISS na primeira leitura, HIT na segunda sem ir ao banco")
    void detalheMissDepoisHit() {
        when(produtoDAO.findById(1L)).thenReturn(produto(1, "10.00"));

        assertEquals(Consulta.Origem.BANCO, service.consultarProduto(1L).origem());
        Consulta<?> segunda = service.consultarProduto(1L);
        assertEquals(Consulta.Origem.CACHE, segunda.origem());
        verify(produtoDAO, times(1)).findById(1L);
    }

    @Test
    @DisplayName("detalhe: produto inexistente é 404 e não vai para o cache")
    void inexistenteNaoECacheado() {
        assertThrows(NaoEncontradoException.class, () -> service.consultarProduto(77L));
        assertFalse(armazem.dados.containsKey("produto:77"));
        assertThrows(NaoEncontradoException.class, () -> service.consultarProduto(77L));
        verify(produtoDAO, times(2)).findById(77L);
    }

    // ---------- vitrine (#42) ----------

    @Test
    @DisplayName("vitrine: cópia com menos de 60 s é servida sem consultar o banco")
    void vitrineRecente() {
        when(produtoDAO.listarVitrine(isNull(), isNull(), eq(0), eq(20), eq(OrdemVitrine.RECENTES)))
                .thenReturn(pagina("10.00"));

        assertEquals(Consulta.Origem.BANCO, service.listarProdutos(null, null, 0, 20, OrdemVitrine.RECENTES).origem());
        relogio.avancar(Duration.ofSeconds(59));
        Consulta<Pagina<br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse>> segunda =
                service.listarProdutos(null, null, 0, 20, OrdemVitrine.RECENTES);
        assertEquals(Consulta.Origem.CACHE, segunda.origem());
        assertEquals(59, segunda.idadeSegundos());
        assertEquals(new BigDecimal("10.00"), segunda.valor().itens().get(0).preco());
        verify(produtoDAO, times(1)).listarVitrine(any(), any(), anyInt(), anyInt(), any());
    }

    @Test
    @DisplayName("vitrine: depois de 60 s volta ao banco e renova a cópia")
    void vitrineRenova() {
        when(produtoDAO.listarVitrine(any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(pagina("10.00"), pagina("12.00"));

        service.listarProdutos(null, null, 0, 20, OrdemVitrine.RECENTES);
        relogio.avancar(Duration.ofSeconds(61));
        Consulta<Pagina<br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse>> nova =
                service.listarProdutos(null, null, 0, 20, OrdemVitrine.RECENTES);

        assertEquals(Consulta.Origem.BANCO, nova.origem());
        assertEquals(new BigDecimal("12.00"), nova.valor().itens().get(0).preco());
    }

    @Test
    @DisplayName("vitrine: banco fora com cópia velha devolve a reserva marcada como desatualizada")
    void vitrineReserva() {
        when(produtoDAO.listarVitrine(any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(pagina("10.00"))
                .thenThrow(bancoFora());

        service.listarProdutos(5L, null, 0, 20, OrdemVitrine.PRECO);
        relogio.avancar(Duration.ofHours(2));
        Consulta<Pagina<br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse>> reserva =
                service.listarProdutos(5L, null, 0, 20, OrdemVitrine.PRECO);

        assertEquals(Consulta.Origem.RESERVA, reserva.origem());
        assertEquals(7200, reserva.idadeSegundos());
        assertEquals(1, reserva.valor().itens().size());
    }

    @Test
    @DisplayName("vitrine: banco fora sem cópia é 503, nunca uma lista vazia")
    void vitrineSemReserva() {
        when(produtoDAO.listarVitrine(any(), any(), anyInt(), anyInt(), any())).thenThrow(bancoFora());
        assertThrows(ServicoIndisponivelException.class,
                () -> service.listarProdutos(null, null, 0, 20, OrdemVitrine.RECENTES));
    }

    @Test
    @DisplayName("vitrine: a reserva é guardada por 24 h e cada filtro tem a sua chave")
    void vitrineChaves() {
        when(produtoDAO.listarVitrine(any(), any(), anyInt(), anyInt(), any())).thenReturn(pagina("1.00"));

        service.listarProdutos(1L, null, 0, 20, OrdemVitrine.RECENTES);
        service.listarProdutos(2L, null, 0, 20, OrdemVitrine.RECENTES);
        service.listarProdutos(1L, null, 0, 20, OrdemVitrine.PRECO);

        assertEquals(3, armazem.dados.size());
        assertTrue(armazem.validades.values().stream().allMatch(VitrineCache.RESERVA::equals));
        assertTrue(armazem.dados.keySet().stream().allMatch(k -> k.matches("vitrine:[0-9a-f]{32}")));
    }

    @Test
    @DisplayName("vitrine: size acima de 50 é limitado a 50")
    void vitrineLimitaTamanho() {
        when(produtoDAO.listarVitrine(any(), any(), anyInt(), anyInt(), any())).thenReturn(pagina("1.00"));
        service.listarProdutos(null, null, 0, 500, OrdemVitrine.RECENTES);
        verify(produtoDAO).listarVitrine(null, null, 0, 50, OrdemVitrine.RECENTES);
    }
}
