-- ============================================================
-- Issue #37: consulta de credenciais para o login (POST /auth/login)
-- Pré-requisito: 01_grants_app_ecommerce.sql
--
-- PROBLEMA
-- O login acontece ANTES de existir um usuário no contexto: a requisição é
-- anônima. As policies de usuario só liberam o próprio usuário ou o ADMIN,
-- então um SELECT por e-mail feito como app_ecommerce nunca encontra a
-- conta, e afrouxar a policy exporia hashes de senha de todos.
--
-- DECISÃO
-- Uma função SECURITY DEFINER, mesmo padrão de baixar_estoque_pedido (12),
-- que devolve só o necessário para conferir a senha de UM e-mail: id, hash,
-- papel e se está ativo. Ela não lista usuários nem aceita curingas.
-- A tabela continua com FORCE ROW LEVEL SECURITY para todo o resto.
--
-- Roda com o dono da função (postgres no Supabase, que tem BYPASSRLS).
-- ============================================================

CREATE OR REPLACE FUNCTION auth_buscar_credencial(p_email TEXT)
    RETURNS TABLE (id BIGINT, senha_hash VARCHAR, role VARCHAR, ativo BOOLEAN)
    LANGUAGE sql
    STABLE
    SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT u.id, u.senha_hash, u.role, u.ativo
      FROM usuario u
     WHERE lower(u.email) = lower(p_email);
$$;

REVOKE ALL ON FUNCTION auth_buscar_credencial(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION auth_buscar_credencial(TEXT) TO app_ecommerce;
