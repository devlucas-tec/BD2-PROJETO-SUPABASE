package br.edu.ifpb.es.daw.dao;

/**
 * Consulta de credenciais para o login (issue #37), via a função
 * auth_buscar_credencial de 16_auth_login.sql.
 */
public interface CredencialDAO {

    record Credencial(Long id, String senhaHash, String role, boolean ativo) {}

    /** @return a credencial do e-mail, ou null se não existir */
    Credencial buscarPorEmail(String email);
}
