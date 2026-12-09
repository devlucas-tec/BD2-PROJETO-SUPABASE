package br.edu.ifpb.es.daw.service;

/**
 * Resultado de uma leitura e de onde ele veio, para a API montar os
 * cabeçalhos X-Cache e X-Data-Stale (issues #40 e #42).
 */
public record Consulta<T>(T valor, Origem origem, long idadeSegundos) {

    public enum Origem {
        /** Veio do cache, dentro da validade. */
        CACHE,
        /** Veio do banco agora. */
        BANCO,
        /** O banco falhou: cópia reserva, possivelmente desatualizada. */
        RESERVA
    }

    public static <T> Consulta<T> doBanco(T valor) {
        return new Consulta<>(valor, Origem.BANCO, 0);
    }

    public static <T> Consulta<T> doCache(T valor, long idadeSegundos) {
        return new Consulta<>(valor, Origem.CACHE, idadeSegundos);
    }

    public static <T> Consulta<T> reserva(T valor, long idadeSegundos) {
        return new Consulta<>(valor, Origem.RESERVA, idadeSegundos);
    }
}
