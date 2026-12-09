-- =============================================================================
-- 20_produto_imagem.sql — metadados das imagens de produto (issue #41)
-- =============================================================================
-- O arquivo fica no object store (S3); o banco guarda só a CHAVE e os
-- metadados. A URL de acesso é gerada a cada resposta e expira: nunca é
-- gravada aqui nem no cache.
--
-- RLS: leitura pública (como produto); inserir e apagar só o vendedor dono do
-- produto ou ADMIN; alterar só ADMIN (a API nunca altera, só cria e apaga).
--
-- Regras também garantidas no banco, além da API:
-- - tipos aceitos: JPEG, PNG e WebP; tamanho de 1 byte a 5 MB;
-- - chave no formato produtos/{id_produto}/...;
-- - no máximo 5 imagens por produto (gatilho, com o produto travado).
--
-- Idempotente: pode rodar de novo sem erro.
-- =============================================================================

CREATE SEQUENCE IF NOT EXISTS seq_produto_imagem_id;

CREATE TABLE IF NOT EXISTS produto_imagem (
    id            BIGINT       NOT NULL DEFAULT nextval('seq_produto_imagem_id'),
    id_produto    BIGINT       NOT NULL,
    chave         VARCHAR(300) NOT NULL,
    content_type  VARCHAR(20)  NOT NULL,
    tamanho_bytes BIGINT       NOT NULL,
    data_criacao  TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT pk_produto_imagem PRIMARY KEY (id),
    CONSTRAINT uq_produto_imagem_chave UNIQUE (chave),
    CONSTRAINT fk_produto_imagem_produto FOREIGN KEY (id_produto)
        REFERENCES produto (id_produto) ON DELETE CASCADE,
    CONSTRAINT chk_produto_imagem_tipo
        CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp')),
    CONSTRAINT chk_produto_imagem_tamanho
        CHECK (tamanho_bytes > 0 AND tamanho_bytes <= 5242880),
    CONSTRAINT chk_produto_imagem_chave
        CHECK (chave LIKE 'produtos/' || id_produto || '/%')
);

CREATE INDEX IF NOT EXISTS idx_produto_imagem_produto ON produto_imagem (id_produto);

GRANT SELECT, INSERT, UPDATE, DELETE ON produto_imagem TO app_ecommerce;
GRANT USAGE, SELECT ON SEQUENCE seq_produto_imagem_id TO app_ecommerce;

-- Limite de 5 imagens por produto. Trava a linha do produto para que duas
-- confirmações simultâneas não passem as duas da 5ª para a 6ª imagem.
CREATE OR REPLACE FUNCTION produto_imagem_limite() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM 1 FROM produto WHERE id_produto = NEW.id_produto FOR UPDATE;
    IF (SELECT count(*) FROM produto_imagem WHERE id_produto = NEW.id_produto) >= 5 THEN
        RAISE EXCEPTION 'Produto % já tem 5 imagens', NEW.id_produto
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_produto_imagem_limite ON produto_imagem;
CREATE TRIGGER trg_produto_imagem_limite
    BEFORE INSERT ON produto_imagem
    FOR EACH ROW EXECUTE FUNCTION produto_imagem_limite();

ALTER TABLE produto_imagem ENABLE ROW LEVEL SECURITY;
ALTER TABLE produto_imagem FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS produto_imagem_select ON produto_imagem;
DROP POLICY IF EXISTS produto_imagem_insert ON produto_imagem;
DROP POLICY IF EXISTS produto_imagem_update ON produto_imagem;
DROP POLICY IF EXISTS produto_imagem_delete ON produto_imagem;

CREATE POLICY produto_imagem_select ON produto_imagem FOR SELECT
    USING (true);

CREATE POLICY produto_imagem_insert ON produto_imagem FOR INSERT
    WITH CHECK (
        current_setting('app.usuario_role', true) = 'ADMIN'
        OR EXISTS (SELECT 1 FROM produto p
                    WHERE p.id_produto = produto_imagem.id_produto
                      AND p.id_vendedor = NULLIF(current_setting('app.usuario_id', true), '')::bigint)
    );

CREATE POLICY produto_imagem_update ON produto_imagem FOR UPDATE
    USING      (current_setting('app.usuario_role', true) = 'ADMIN')
    WITH CHECK (current_setting('app.usuario_role', true) = 'ADMIN');

CREATE POLICY produto_imagem_delete ON produto_imagem FOR DELETE
    USING (
        current_setting('app.usuario_role', true) = 'ADMIN'
        OR EXISTS (SELECT 1 FROM produto p
                    WHERE p.id_produto = produto_imagem.id_produto
                      AND p.id_vendedor = NULLIF(current_setting('app.usuario_id', true), '')::bigint)
    );

DO $$
BEGIN
    IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid = 'produto_imagem'::regclass) THEN
        RAISE EXCEPTION 'produto_imagem sem ENABLE + FORCE ROW LEVEL SECURITY';
    END IF;
    IF (SELECT count(*) FROM pg_policies WHERE tablename = 'produto_imagem') <> 4 THEN
        RAISE EXCEPTION 'produto_imagem deveria ter 4 policies';
    END IF;
    RAISE NOTICE '20_produto_imagem.sql aplicado';
END
$$;
