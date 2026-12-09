package br.edu.ifpb.es.daw.cache;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.dao.Pagina;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Cópias da vitrine (issue #42), em vitrine:{hash dos filtros}.
 *
 * Cada cópia guarda o instante em que foi gerada e tem duas validades:
 * - até RECENTE (60 s) ela é servida direto, sem ir ao banco;
 * - até RESERVA (24 h) ela só é usada se o banco falhar (stale-if-error).
 *
 * A vitrine é a parte AP da aplicação: um preço alguns minutos atrasado é
 * aceitável, a vitrine fora do ar não. Checkout e escritas nunca leem daqui.
 */
@Component
public class VitrineCache {

    public static final Duration RECENTE = Duration.ofSeconds(60);
    public static final Duration RESERVA = Duration.ofHours(24);
    private static final Logger LOG = LoggerFactory.getLogger(VitrineCache.class);
    private static final TypeReference<Copia> TIPO = new TypeReference<>() { };

    private final ArmazemCache armazem;
    private final ObjectMapper json;
    private final Clock relogio;

    @org.springframework.beans.factory.annotation.Autowired
    public VitrineCache(ArmazemCache armazem, ObjectMapper json) {
        this(armazem, json, Clock.systemUTC());
    }

    public VitrineCache(ArmazemCache armazem, ObjectMapper json, Clock relogio) {
        this.armazem = armazem;
        this.json = json;
        this.relogio = relogio;
    }

    /** Uma listagem guardada e o instante em que saiu do banco. */
    public record Copia(Instant geradaEm, Pagina<ProdutoResponse> pagina) {
        public boolean recente(Instant agora) {
            return geradaEm.plus(RECENTE).isAfter(agora);
        }

        public long idadeSegundos(Instant agora) {
            return Math.max(0, Duration.between(geradaEm, agora).toSeconds());
        }
    }

    public static String chave(Long categoria, Long vendedor, int pagina, int tamanho, String ordem) {
        String filtros = "categoria=" + categoria + "&vendedor=" + vendedor + "&page=" + pagina
                + "&size=" + tamanho + "&ordem=" + ordem;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(filtros.getBytes(StandardCharsets.UTF_8));
            return "vitrine:" + HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Instant agora() {
        return relogio.instant();
    }

    public Optional<Copia> ler(String chave) {
        return armazem.ler(chave).flatMap(texto -> {
            try {
                return Optional.of(json.readValue(texto, TIPO));
            } catch (JsonProcessingException e) {
                LOG.warn("Cópia inválida em {}: {}", chave, e.getOriginalMessage());
                armazem.apagar(chave);
                return Optional.empty();
            }
        });
    }

    public void guardar(String chave, Pagina<ProdutoResponse> pagina) {
        try {
            armazem.gravar(chave, json.writeValueAsString(new Copia(agora(), pagina)), RESERVA);
        } catch (JsonProcessingException e) {
            LOG.warn("Não foi possível serializar a vitrine {}: {}", chave, e.getOriginalMessage());
        }
    }
}
