package br.edu.ifpb.es.daw.dao.impl;

import br.edu.ifpb.es.daw.dao.CredencialDAO;
import br.edu.ifpb.es.daw.dao.TransactionalDataAccess;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class CredencialDAOImpl implements CredencialDAO {

    private static final String SQL = "SELECT id, senha_hash, role, ativo FROM auth_buscar_credencial(?)";

    @Override
    public Credencial buscarPorEmail(String email) {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            try (PreparedStatement stmt = conn.prepareStatement(SQL)) {
                stmt.setString(1, email);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    return new Credencial(rs.getLong("id"), rs.getString("senha_hash"),
                            rs.getString("role"), rs.getBoolean("ativo"));
                }
            }
        });
    }
}
