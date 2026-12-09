-- =============================================================================
-- 19_indice_vitrine.sql — índice da vitrine (issue #42)
-- =============================================================================
-- GET /produtos?categoria=X&ordem=preco filtra por categoria e ordena pelo
-- menor preço. O índice (id_categoria, preco) entrega as linhas já nessa
-- ordem: o banco lê só a primeira página do índice em vez de ordenar a
-- categoria inteira.
--
-- Conferência com EXPLAIN ANALYZE: docs/explain-vitrine.sql (gera volume
-- dentro de uma transação e desfaz tudo no fim).
--
-- Idempotente: pode rodar de novo sem erro.
-- =============================================================================

CREATE INDEX IF NOT EXISTS idx_produto_categoria_preco
    ON produto (id_categoria, preco);

DO $$
BEGIN
    IF to_regclass('public.idx_produto_categoria_preco') IS NULL THEN
        RAISE EXCEPTION 'idx_produto_categoria_preco não foi criado';
    END IF;
    RAISE NOTICE '19_indice_vitrine.sql aplicado';
END
$$;
