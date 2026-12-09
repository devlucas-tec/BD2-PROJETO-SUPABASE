# Cache, pool e vitrine resiliente: medições

Issues #40 (cache-aside em `GET /produtos/{id}`) e #42 (vitrine rápida e disponível).

## Ambiente da medição

As medições abaixo foram feitas **localmente**:
- PostgreSQL 16 em Docker;
- Redis 7 em Docker;
- API em `java -jar`;
- cliente Python com 8 requisições concorrentes, 400 requisições por cenário depois de 50 de aquecimento.

A base tinha 30 mil produtos em 3 categorias, inseridos só para a medição e removidos depois.

Banco e cache estão na mesma máquina, então os números mostram o ganho **relativo**. No Supabase cada ida ao banco atravessa a rede, a abertura de conexão é mais cara (TLS + pooler) e a diferença entre os cenários tende a ser maior.

Cenários:

| Cenário | Pool | Índice `(id_categoria, preco)` | Cache Redis |
| :--- | :--- | :--- | :--- |
| antes | não (`DB_POOL=false`, DriverManager) | não | não (`CACHE_ATIVO=false`) |
| pool + índice | HikariCP | sim | não |
| completo | HikariCP | sim | sim |

## Vitrine: `GET /produtos?categoria=X&ordem=preco&page=0..9`

| Cenário | p50 | p95 | req/s |
| :--- | ---: | ---: | ---: |
| antes | 91,7 ms | 128,5 ms | 85 |
| pool + índice | 26,7 ms | 57,9 ms | 264 |
| completo | 15,3 ms | 37,2 ms | 432 |

O p95 caiu de 128,5 ms para 37,2 ms, uma redução de 71%.

## Detalhe: `GET /produtos/{id}`

| Cenário | p50 | p95 | req/s |
| :--- | ---: | ---: | ---: |
| antes | 52,8 ms | 82,7 ms | 143 |
| pool + índice | 15,2 ms | 28,7 ms | 475 |
| completo | 10,5 ms | 26,0 ms | 648 |

### HIT x MISS

Requisições sequenciais, com a chave apagada antes de cada MISS.

| | p50 | p95 |
| :--- | ---: | ---: |
| MISS (banco + gravação no Redis) | 10,5 ms | 32,4 ms |
| HIT (só Redis) | 5,4 ms | 27,7 ms |

O maior ganho veio do **pool**: abrir uma conexão nova a cada operação custava mais que a consulta. O cache tira mais metade do tempo do detalhe e, principalmente, tira a carga do banco: no cenário completo nenhuma das 800 leituras medidas chegou ao banco.

## Índice: `docs/explain-vitrine.sql`

O script gera 200 mil produtos dentro de uma transação, roda o `EXPLAIN ANALYZE` sem e com o índice e desfaz tudo no `ROLLBACK`. A consulta é a mesma do `ProdutoDAOImpl` com `ordem=preco`.

| | Plano | Tempo |
| :--- | :--- | ---: |
| sem índice | Bitmap Heap Scan em 66 668 linhas + Sort top-N | 37,3 ms |
| com índice | `Index Scan using idx_produto_categoria_preco`, lê 21 linhas | 0,22 ms |

Durante a análise apareceu um problema: a primeira versão da paginação calculava o total com `count(*) OVER ()`. Isso obrigava o banco a ler a categoria inteira antes do `LIMIT`. Com o índice o plano até mudava, mas ficava **mais lento** (87 ms).

O total agora sai de um `COUNT` separado, na mesma transação. Ele usa só índice e leva cerca de 19 ms para 66 mil linhas. A página em si lê apenas as linhas que devolve.

## Banco fora do ar

O teste usou `docker pause` no PostgreSQL, que deixa o banco travado sem responder, um caso mais difícil que o de conexão recusada.

| Requisição | Resultado | Tempo |
| :--- | :--- | ---: |
| `GET /produtos` já consultado (cópia com 83 s) | **200**, `X-Data-Stale: true`, `Warning: 110 ...`, `Age: 83` | 2,0 s |
| `GET /produtos` de uma página nunca consultada | **503**, "Vitrine indisponível: o banco não respondeu e não há cópia recente desta listagem" | 2,0 s |
| `POST /checkout` | **503**, "Banco de dados indisponível". Não usa o cache | 2,0 s |
| `GET /produtos` com o banco de volta | **200**, `X-Cache: MISS`, dado atualizado, sem reiniciar a API | — |
| `POST /checkout` com o banco de volta | **201** | — |

Os 2 s são o tempo limite do pool (`DB_POOL_TIMEOUT_MS`). Os outros limites também são de 2 s:
- `connectTimeout`;
- `statement_timeout` (por transação, com `set_config(..., true)`).

O `socketTimeout` é de 5 s, uma folga acima do `statement_timeout`.

## Redis fora do ar

Com o Redis inacessível, toda leitura segue pelo banco e devolve 200.

Depois da primeira falha o cliente deixa o Redis de lado por `REDIS_PAUSA_MS` (5 s), para não pagar o tempo limite de 200 ms em cada requisição. Passada a pausa, ele tenta de novo sozinho.

Testes: `RedisArmazemCacheTest.redisInacessivel` e `CatalogoServiceCacheTest`.

## Pool e RLS

`PoolContextoIntegrationTest` roda 200 transações autenticadas e depois 200 anônimas em 8 threads. Nenhuma das anônimas vê `app.usuario_id` ou `app.usuario_role` de outra, e todas reaproveitam no máximo `DB_POOL_SIZE` conexões.

O mesmo teste confere que o `statement_timeout` de 2 s corta uma consulta lenta com SQLSTATE 57014 e que a conexão volta saudável ao pool.

A matriz `docs/testes-rls.sql` (224 casos) e a coleção Postman (19 requisições) continuam passando com o pool.

## Como reproduzir

```bash
# 1. Redis local
docker run -d --name bd2-redis -p 6379:6379 redis:7
# 2. .env: REDIS_URL=redis://localhost:6379
# 3. API
./mvnw -DskipTests package
java -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
# 4. Cenário "antes": DB_POOL=false CACHE_ATIVO=false java -jar ...
curl -i "http://localhost:8080/produtos/1"     # X-Cache: MISS, depois HIT
```
