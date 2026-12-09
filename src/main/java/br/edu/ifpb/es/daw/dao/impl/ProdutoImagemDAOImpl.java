package br.edu.ifpb.es.daw.dao.impl;

import br.edu.ifpb.es.daw.dao.ProdutoImagemDAO;
import br.edu.ifpb.es.daw.dao.RowMapper;
import br.edu.ifpb.es.daw.dao.TransactionalDataAccess;
import br.edu.ifpb.es.daw.entities.ProdutoImagem;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** DAO JDBC de produto_imagem (issue #41), sempre pelo TransactionalDataAccess. */
public class ProdutoImagemDAOImpl implements ProdutoImagemDAO {

    private static final String COLUNAS = "id, id_produto, chave, content_type, tamanho_bytes, data_criacao";

    private static final RowMapper<ProdutoImagem> MAPPER = rs -> {
        ProdutoImagem i = new ProdutoImagem();
        i.setId(rs.getLong("id"));
        i.setIdProduto(rs.getLong("id_produto"));
        i.setChave(rs.getString("chave"));
        i.setContentType(rs.getString("content_type"));
        i.setTamanhoBytes(rs.getLong("tamanho_bytes"));
        Timestamp criacao = rs.getTimestamp("data_criacao");
        i.setDataCriacao(criacao == null ? null : criacao.toLocalDateTime());
        return i;
    };

    // RETURNING funciona aqui porque a leitura de produto_imagem é pública.
    private static final String INSERT_SQL = """
            INSERT INTO produto_imagem (id_produto, chave, content_type, tamanho_bytes)
            VALUES (?, ?, ?, ?)
            RETURNING id, data_criacao
            """;
    private static final String FIND_BY_ID_SQL = "SELECT " + COLUNAS + " FROM produto_imagem WHERE id = ?";
    private static final String FIND_BY_PRODUTO_SQL =
            "SELECT " + COLUNAS + " FROM produto_imagem WHERE id_produto = ? ORDER BY id";
    private static final String COUNT_SQL = "SELECT count(*) FROM produto_imagem WHERE id_produto = ?";
    private static final String DELETE_SQL = "DELETE FROM produto_imagem WHERE id = ?";

    @Override
    public void salvar(ProdutoImagem imagem) {
        TransactionalDataAccess.executeInTransactionVoid(conn -> {
            try (PreparedStatement st = conn.prepareStatement(INSERT_SQL)) {
                st.setLong(1, imagem.getIdProduto());
                st.setString(2, imagem.getChave());
                st.setString(3, imagem.getContentType());
                st.setLong(4, imagem.getTamanhoBytes());
                try (ResultSet rs = st.executeQuery()) {
                    rs.next();
                    imagem.setId(rs.getLong("id"));
                    imagem.setDataCriacao(rs.getTimestamp("data_criacao").toLocalDateTime());
                }
            }
        });
    }

    @Override
    public ProdutoImagem buscar(Long id) {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            try (PreparedStatement st = conn.prepareStatement(FIND_BY_ID_SQL)) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    return rs.next() ? MAPPER.mapRow(rs) : null;
                }
            }
        });
    }

    @Override
    public List<ProdutoImagem> listarPorProduto(Long idProduto) {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            List<ProdutoImagem> imagens = new ArrayList<>();
            try (PreparedStatement st = conn.prepareStatement(FIND_BY_PRODUTO_SQL)) {
                st.setLong(1, idProduto);
                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        imagens.add(MAPPER.mapRow(rs));
                    }
                }
            }
            return imagens;
        });
    }

    @Override
    public int contarPorProduto(Long idProduto) {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            try (PreparedStatement st = conn.prepareStatement(COUNT_SQL)) {
                st.setLong(1, idProduto);
                try (ResultSet rs = st.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    @Override
    public boolean remover(Long id) {
        return TransactionalDataAccess.executeInTransaction(conn -> {
            try (PreparedStatement st = conn.prepareStatement(DELETE_SQL)) {
                st.setLong(1, id);
                return st.executeUpdate() == 1;
            }
        });
    }
}
