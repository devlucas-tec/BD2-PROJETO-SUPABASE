package br.edu.ifpb.es.daw.cache;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Armazém de teste: guarda em um mapa e registra a última validade pedida. */
public class ArmazemEmMemoria implements ArmazemCache {

    public final Map<String, String> dados = new ConcurrentHashMap<>();
    public final Map<String, Duration> validades = new ConcurrentHashMap<>();

    @Override
    public Optional<String> ler(String chave) {
        return Optional.ofNullable(dados.get(chave));
    }

    @Override
    public void gravar(String chave, String valor, Duration validade) {
        dados.put(chave, valor);
        validades.put(chave, validade);
    }

    @Override
    public void apagar(String... chaves) {
        for (String chave : chaves) {
            dados.remove(chave);
        }
    }

    @Override
    public boolean ativo() {
        return true;
    }
}
