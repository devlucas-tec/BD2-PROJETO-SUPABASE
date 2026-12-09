-- =============================================================================
-- docs/explain-vitrine.sql — confere o uso do índice da vitrine (issue #42)
-- =============================================================================
-- Com poucos produtos o planejador prefere ler a tabela inteira, e o
-- EXPLAIN não mostra nada de útil. Por isso este script gera 200 mil
-- produtos dentro de uma transação, compara o plano sem e com o índice
-- (id_categoria, preco) e desfaz tudo no ROLLBACK final.
--
-- As consultas são as do ProdutoDAOImpl.listarVitrine com ordem=preco: a
-- página (com LIMIT) e o total (COUNT separado).
--
-- Rodar como o dono das tabelas (postgres no Supabase), depois do seed:
--   psql "$DB_URL_ADMIN" -f docs/explain-vitrine.sql
-- =============================================================================

BEGIN;

INSERT INTO produto (nome, descricao, estoque, preco, id_vendedor, id_categoria)
SELECT 'Carga ' || g,
       NULL,
       g % 50,
       round((random() * 5000)::numeric, 2),
       (SELECT min(id) FROM vendedor),
       c.ids[1 + g % array_length(c.ids, 1)]
FROM generate_series(1, 200000) AS g,
     (SELECT array_agg(id ORDER BY id) AS ids FROM categoria) AS c;

ANALYZE produto;

\echo '=== SEM o índice (id_categoria, preco) ==='
DROP INDEX IF EXISTS idx_produto_categoria_preco;
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT p.id_produto, p.nome, p.preco
FROM produto p
JOIN categoria c ON c.id = p.id_categoria
WHERE p.id_categoria = (SELECT min(id) FROM categoria)
ORDER BY p.preco, p.id_produto
LIMIT 20 OFFSET 0;

\echo '=== COM o índice (id_categoria, preco) ==='
CREATE INDEX idx_produto_categoria_preco ON produto (id_categoria, preco);
ANALYZE produto;
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT p.id_produto, p.nome, p.preco
FROM produto p
JOIN categoria c ON c.id = p.id_categoria
WHERE p.id_categoria = (SELECT min(id) FROM categoria)
ORDER BY p.preco, p.id_produto
LIMIT 20 OFFSET 0;

\echo '=== Total da página (COUNT separado, só índice) ==='
EXPLAIN (ANALYZE, COSTS OFF)
SELECT count(*) FROM produto p WHERE p.id_categoria = (SELECT min(id) FROM categoria);

-- Desfaz a carga, o DROP e o CREATE: o banco volta exatamente como estava.
ROLLBACK;
