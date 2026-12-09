-- ============================================================
-- Issue #39: bloqueio otimista em produto
-- Pré-requisitos: 02, 03, 12 e 17
--
-- PROBLEMA: atualização perdida
-- A e B abrem o mesmo produto. A salva o preço novo; B salva a descrição
-- nova com o preço que leu antes, e apaga sem saber a alteração de A.
-- O mesmo acontece com o estoque: um PUT montado antes de uma venda
-- devolveria ao produto o estoque antigo.
--
-- DECISÃO
-- Cada produto ganha um número de versão. Quem edita informa a versão que
-- leu, e o UPDATE só é aceito se ela ainda for a atual:
--     UPDATE produto SET ..., versao = versao + 1
--      WHERE id_produto = ? AND versao = ?
-- 0 linhas afetadas significa conflito, e a API responde 409.
-- É "otimista" porque nada fica travado durante a edição: conflitos são
-- raros no catálogo, e o custo só aparece quando eles acontecem.
--
-- Toda escrita em produto sobe a versão, inclusive as que mexem só no
-- estoque (atualizarEstoque, checkout e cancelamento). Assim um PUT com
-- dados lidos antes de uma venda é recusado em vez de sobrescrever o
-- estoque.
-- ============================================================

ALTER TABLE produto ADD COLUMN IF NOT EXISTS versao BIGINT NOT NULL DEFAULT 0;

-- Checkout: igual ao script 12, agora subindo a versão de cada produto vendido.
CREATE OR REPLACE FUNCTION baixar_estoque_pedido(p_id_pedido BIGINT)
    RETURNS VOID
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_usuario BIGINT := nullif(current_setting('app.usuario_id', true), '')::bigint;
    v_role    TEXT   := current_setting('app.usuario_role', true);
    v_cliente BIGINT;
    v_baixado BOOLEAN;
    v_item    RECORD;
BEGIN
    SELECT id_cliente, estoque_baixado INTO v_cliente, v_baixado
      FROM pedido
     WHERE id_pedido = p_id_pedido
       FOR UPDATE;

    IF NOT FOUND OR (v_cliente IS DISTINCT FROM v_usuario AND v_role IS DISTINCT FROM 'ADMIN') THEN
        RAISE EXCEPTION 'Pedido % nao encontrado', p_id_pedido USING ERRCODE = '42501';
    END IF;

    IF v_baixado THEN
        RAISE EXCEPTION 'Estoque do pedido % ja foi baixado', p_id_pedido USING ERRCODE = 'P0001';
    END IF;

    FOR v_item IN
        SELECT id_produto, quantidade FROM item_pedido
         WHERE id_pedido = p_id_pedido
         ORDER BY id_produto
    LOOP
        UPDATE produto
           SET estoque = estoque - v_item.quantidade,
               versao = versao + 1,
               data_atualizacao = now()
         WHERE id_produto = v_item.id_produto
           AND estoque >= v_item.quantidade;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'Estoque insuficiente para o produto %', v_item.id_produto
                USING ERRCODE = 'P0001';
        END IF;
    END LOOP;

    UPDATE pedido SET estoque_baixado = true WHERE id_pedido = p_id_pedido;
END;
$$;

-- Cancelamento: igual ao script 17, agora subindo a versão ao devolver o estoque.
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
           SET estoque = pr.estoque + ip.quantidade,
               versao = pr.versao + 1,
               data_atualizacao = now()
          FROM item_pedido ip
         WHERE ip.id_pedido = p_id_pedido
           AND pr.id_produto = ip.id_produto;
    END IF;

    UPDATE pedido
       SET status = 'CANCELADO', estoque_baixado = false
     WHERE id_pedido = p_id_pedido;
END;
$$;
