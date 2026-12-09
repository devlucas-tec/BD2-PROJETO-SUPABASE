package br.edu.ifpb.es.daw.cache;

import br.edu.ifpb.es.daw.config.AppEnv;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import redis.clients.jedis.ConnectionPoolConfig;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.util.JedisURIHelper;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Redis via Jedis, configurado por REDIS_URL (redis:// ou rediss:// com TLS).
 * Sem REDIS_URL, ou com CACHE_ATIVO=false, o cache fica desligado.
 *
 * Tempo limite curto (REDIS_TIMEOUT_MS, padrão 200 ms): um cache lento não
 * pode deixar a API mais lenta que o próprio banco. Depois de uma falha o
 * Redis fica desligado por REDIS_PAUSA_MS (padrão 5 s), para que cada
 * requisição não pague o tempo limite de novo; passada a pausa, ele é tentado
 * outra vez sozinho, sem reiniciar a aplicação.
 */
@Component
public class RedisArmazemCache implements ArmazemCache {

    private static final Logger LOG = LoggerFactory.getLogger(RedisArmazemCache.class);

    private final JedisPooled redis;
    private final long pausaMs;
    private volatile long desligadoAte;

    @org.springframework.beans.factory.annotation.Autowired
    public RedisArmazemCache() {
        // CACHE_ATIVO=false desliga o cache sem apagar REDIS_URL (medições "antes", por exemplo).
        this(AppEnv.getBoolean("CACHE_ATIVO", true) ? AppEnv.get("REDIS_URL") : null,
                AppEnv.getInt("REDIS_TIMEOUT_MS", 200), AppEnv.getInt("REDIS_PAUSA_MS", 5000));
    }

    public RedisArmazemCache(String url, int timeoutMs, long pausaMs) {
        this.pausaMs = pausaMs;
        if (url == null || url.isBlank()) {
            LOG.info("REDIS_URL não definida: cache desligado, toda leitura vai ao banco");
            this.redis = null;
            return;
        }
        URI uri = URI.create(url.trim());
        DefaultJedisClientConfig.Builder cliente = DefaultJedisClientConfig.builder()
                .connectionTimeoutMillis(timeoutMs)
                .socketTimeoutMillis(timeoutMs)
                .blockingSocketTimeoutMillis(timeoutMs)
                .ssl(JedisURIHelper.isRedisSSLScheme(uri))
                .database(JedisURIHelper.getDBIndex(uri));
        String usuario = JedisURIHelper.getUser(uri);
        String senha = JedisURIHelper.getPassword(uri);
        if (usuario != null) {
            cliente.user(usuario);
        }
        if (senha != null) {
            cliente.password(senha);
        }
        ConnectionPoolConfig pool = new ConnectionPoolConfig();
        pool.setMaxTotal(16);
        pool.setMaxWait(Duration.ofMillis(timeoutMs));
        pool.setTestWhileIdle(false);
        this.redis = new JedisPooled(pool, JedisURIHelper.getHostAndPort(uri), cliente.build());
    }

    @Override
    public boolean ativo() {
        return redis != null;
    }

    @Override
    public Optional<String> ler(String chave) {
        if (!disponivel()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(redis.get(chave));
        } catch (RuntimeException e) {
            falhou("ler " + chave, e);
            return Optional.empty();
        }
    }

    @Override
    public void gravar(String chave, String valor, Duration validade) {
        if (!disponivel()) {
            return;
        }
        try {
            redis.setex(chave, validade.toSeconds(), valor);
        } catch (RuntimeException e) {
            falhou("gravar " + chave, e);
        }
    }

    @Override
    public void apagar(String... chaves) {
        if (redis == null || chaves.length == 0) {
            return;
        }
        // Apagar tenta mesmo durante a pausa: uma chave velha que sobrevive é pior que 200 ms a mais.
        try {
            redis.del(chaves);
        } catch (RuntimeException e) {
            falhou("apagar " + String.join(",", chaves), e);
        }
    }

    private boolean disponivel() {
        return redis != null && System.currentTimeMillis() >= desligadoAte;
    }

    private void falhou(String operacao, RuntimeException e) {
        boolean jaEstavaFora = System.currentTimeMillis() < desligadoAte;
        desligadoAte = System.currentTimeMillis() + pausaMs;
        if (!jaEstavaFora) {
            LOG.warn("Redis indisponível ao {}: {}. Seguindo pelo banco por {} ms", operacao, e.getMessage(), pausaMs);
        }
    }

    @PreDestroy
    public void fechar() {
        if (redis != null) {
            redis.close();
        }
    }
}
