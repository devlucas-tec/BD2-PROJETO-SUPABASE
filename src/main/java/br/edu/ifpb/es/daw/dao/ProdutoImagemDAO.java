package br.edu.ifpb.es.daw.dao;

import br.edu.ifpb.es.daw.entities.ProdutoImagem;

import java.util.List;

/**
 * Metadados de imagens de produto (issue #41). Tabela e policies em
 * 20_produto_imagem.sql: leitura pública, escrita do vendedor dono ou ADMIN.
 */
public interface ProdutoImagemDAO {

    /** Insere e preenche id e dataCriacao. Negado pelo RLS (42501) se não for o dono nem ADMIN. */
    void salvar(ProdutoImagem imagem);

    ProdutoImagem buscar(Long id);

    List<ProdutoImagem> listarPorProduto(Long idProduto);

    int contarPorProduto(Long idProduto);

    /** false quando o RLS escondeu a linha da remoção (não é o dono nem ADMIN). */
    boolean remover(Long id);
}
