-- ============================================================
-- Issue #38: endurecer as escritas do cliente em pedido e item_pedido
-- Pré-requisitos: 11_ddl_rls_pedido_item_pedido.sql e 12_fix_rls_pedido_carrinho.sql
--
-- PROBLEMA (apontado pela matriz de docs/testes-rls.sql)
-- As policies da issue #14 deixam o cliente:
--   - alterar valor_total, cupom e data do próprio pedido depois do checkout;
--   - alterar preço e quantidade dos itens de um pedido fechado;
--   - apagar itens de um pedido fechado;
--   - inserir itens em um pedido que já teve o estoque baixado.
-- Ou seja: uma compra fechada podia ser reescrita pelo próprio comprador.
--
-- DECISÃO
-- 1. item_pedido: o cliente só insere itens no próprio pedido enquanto ele
--    está CRIADO e com o estoque ainda não baixado (é o que o checkout faz,
--    na mesma transação), e pelo preço atual do produto. Alterar e apagar
--    itens passa a ser exclusivo do ADMIN.
-- 2. pedido: uma policy não enxerga a linha antiga (OLD), então não consegue
--    dizer "só o status pode mudar". Um gatilho BEFORE UPDATE faz isso: para
--    quem não é ADMIN, a única alteração aceita é CRIADO -> CANCELADO. As
--    demais levantam 42501, o mesmo código de uma negativa do RLS.
-- 3. Cancelamento: a função cancelar_pedido devolve ao estoque o que o
--    checkout baixou. Sem ela, cancelar deixaria o estoque menor para sempre,
--    e o cliente não tem permissão de UPDATE em produto para corrigir.
-- 4. Identidade: o cadastro público (POST /clientes e /vendedores) roda sem
--    contexto, e usuario_insert/admin_insert aceitavam qualquer linha. Agora
--    só um ADMIN cria usuário com papel ADMIN ou linha em admin.
--
-- Feito com ALTER POLICY e CREATE OR REPLACE: os scripts anteriores já foram
-- aplicados, e reescrevê-los não corrigiria bancos existentes.
-- ============================================================

-- 1. item_pedido -------------------------------------------------------------

ALTER POLICY item_pedido_insert ON item_pedido
    WITH CHECK (
        (EXISTS (SELECT 1
                   FROM pedido p
                  WHERE p.id_pedido = item_pedido.id_pedido
                    AND p.id_cliente = nullif(current_setting('app.usuario_id', true), '')::bigint
                    AND p.status = 'CRIADO'
                    AND NOT p.estoque_baixado)
         AND item_pedido.preco_unitario = (SELECT pr.preco
                                             FROM produto pr
                                            WHERE pr.id_produto = item_pedido.id_produto))
        OR current_setting('app.usuario_role', true) = 'ADMIN'
    );

ALTER POLICY item_pedido_update ON item_pedido
    USING      (current_setting('app.usuario_role', true) = 'ADMIN')
    WITH CHECK (current_setting('app.usuario_role', true) = 'ADMIN');

ALTER POLICY item_pedido_delete ON item_pedido
    USING (current_setting('app.usuario_role', true) = 'ADMIN');

-- 2. pedido ------------------------------------------------------------------

CREATE OR REPLACE FUNCTION pedido_proteger_fechamento()
    RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    IF current_setting('app.usuario_role', true) = 'ADMIN' THEN
        RETURN NEW;
    END IF;

    IF NEW.valor_total IS DISTINCT FROM OLD.valor_total
       OR NEW.id_cliente IS DISTINCT FROM OLD.id_cliente
       OR NEW.id_cupom IS DISTINCT FROM OLD.id_cupom
       OR NEW.data_pedido IS DISTINCT FROM OLD.data_pedido THEN
        RAISE EXCEPTION 'Pedido % fechado: somente o cancelamento e permitido', OLD.id_pedido
            USING ERRCODE = '42501';
    END IF;

    IF NEW.status IS DISTINCT FROM OLD.status
       AND NOT (OLD.status = 'CRIADO' AND NEW.status = 'CANCELADO') THEN
        RAISE EXCEPTION 'Transicao de status % -> % nao permitida', OLD.status, NEW.status
            USING ERRCODE = '42501';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_pedido_proteger_fechamento ON pedido;
CREATE TRIGGER trg_pedido_proteger_fechamento
    BEFORE UPDATE ON pedido
    FOR EACH ROW
    EXECUTE FUNCTION pedido_proteger_fechamento();

-- 3. cancelamento com devolução de estoque ----------------------------------

CREATE OR REPLACE FUNCTION cancelar_pedido(p_id_pedido BIGINT)
    RETURNS VOID
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_usuario BIGINT := nullif(current_setting('app.usuario_id', true), '')::bigint;
    v_role    TEXT   := current_setting('app.usuario_role', true);
    v_cliente BIGINT;
    v_status  TEXT;
    v_baixado BOOLEAN;
BEGIN
    SELECT id_cliente, status, estoque_baixado INTO v_cliente, v_status, v_baixado
      FROM pedido
     WHERE id_pedido = p_id_pedido
       FOR UPDATE;

    IF NOT FOUND OR (v_cliente IS DISTINCT FROM v_usuario AND v_role IS DISTINCT FROM 'ADMIN') THEN
        RAISE EXCEPTION 'Pedido % nao encontrado', p_id_pedido USING ERRCODE = '42501';
    END IF;

    IF v_status = 'CANCELADO'
       OR (v_status <> 'CRIADO' AND v_role IS DISTINCT FROM 'ADMIN') THEN
        RAISE EXCEPTION 'Pedido % com status % nao pode ser cancelado', p_id_pedido, v_status
            USING ERRCODE = 'P0001';
    END IF;

    IF v_baixado THEN
        UPDATE produto pr
           SET estoque = pr.estoque + ip.quantidade, data_atualizacao = now()
          FROM item_pedido ip
         WHERE ip.id_pedido = p_id_pedido
           AND pr.id_produto = ip.id_produto;
    END IF;

    UPDATE pedido
       SET status = 'CANCELADO', estoque_baixado = false
     WHERE id_pedido = p_id_pedido;
END;
$$;

REVOKE ALL ON FUNCTION cancelar_pedido(BIGINT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION cancelar_pedido(BIGINT) TO app_ecommerce;

-- 4. identidade --------------------------------------------------------------

ALTER POLICY usuario_insert ON usuario
    WITH CHECK (role <> 'ADMIN' OR current_setting('app.usuario_role', true) = 'ADMIN');

ALTER POLICY admin_insert ON admin
    WITH CHECK (current_setting('app.usuario_role', true) = 'ADMIN');

-- ============================================================
-- 5. Teste de validação
--    Só vale executado por role SEM BYPASSRLS (app_ecommerce). No SQL Editor
--    do Supabase o teste é PULADO de propósito. A prova completa está em
--    docs/testes-rls.sql e em PedidoFechadoIntegrationTest.
-- ============================================================
DO $$
DECLARE
    v_pedido  BIGINT;
    v_cliente BIGINT;
BEGIN
    IF (SELECT rolbypassrls FROM pg_roles WHERE rolname = current_user) THEN
        RAISE NOTICE 'TESTE PULADO: a role % possui BYPASSRLS. Valide conectando como app_ecommerce.', current_user;
        RETURN;
    END IF;

    PERFORM set_config('app.usuario_role', 'ADMIN', true);
    SELECT id_pedido, id_cliente INTO v_pedido, v_cliente FROM pedido LIMIT 1;
    IF v_pedido IS NULL THEN
        RAISE NOTICE 'Sem pedidos para testar: rode a carga inicial e repita.';
        RETURN;
    END IF;

    PERFORM set_config('app.usuario_id', v_cliente::text, true);
    PERFORM set_config('app.usuario_role', 'CLIENTE', true);
    BEGIN
        UPDATE pedido SET valor_total = 0 WHERE id_pedido = v_pedido;
        RAISE EXCEPTION 'FALHA: cliente alterou valor_total';
    EXCEPTION WHEN insufficient_privilege THEN
        RAISE NOTICE 'OK: cliente nao altera valor_total do pedido fechado';
    END;
END;
$$;
