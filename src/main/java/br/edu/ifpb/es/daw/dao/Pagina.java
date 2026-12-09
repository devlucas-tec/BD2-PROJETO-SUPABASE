package br.edu.ifpb.es.daw.dao;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.function.Function;

/** Uma página de resultados com o total de linhas que atendem ao filtro. */
public record Pagina<T>(List<T> itens, int pagina, int tamanho, long total) {

    @JsonProperty("totalPaginas")
    public int totalPaginas() {
        return tamanho == 0 ? 0 : (int) ((total + tamanho - 1) / tamanho);
    }

    public <R> Pagina<R> map(Function<T, R> conversor) {
        return new Pagina<>(itens.stream().map(conversor).toList(), pagina, tamanho, total);
    }
}
