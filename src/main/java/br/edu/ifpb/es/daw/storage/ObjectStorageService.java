package br.edu.ifpb.es.daw.storage;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Object store para arquivos (issue #41). Nada aqui é específico de um
 * provedor: Supabase Storage, AWS S3 ou MinIO mudam só as variáveis S3_*.
 *
 * O arquivo nunca passa pela API: o cliente envia e baixa direto do object
 * store com URLs pré-assinadas, que expiram. Por isso a URL nunca é guardada
 * (nem no banco nem no cache): guarda-se a chave e gera-se a URL a cada resposta.
 */
public interface ObjectStorageService {

    /** false quando as variáveis S3_* não estão configuradas. */
    boolean ativo();

    /** URL de PUT para enviar o arquivo; o cliente deve mandar os cabeçalhos indicados. */
    UrlAssinada urlDeEnvio(String chave, String contentType, Duration validade);

    /** URL de GET para exibir o arquivo. */
    UrlAssinada urlDeLeitura(String chave, Duration validade);

    /** HeadObject: tipo e tamanho do arquivo enviado, ou vazio se ele não existe. */
    Optional<Metadados> metadados(String chave);

    /** Primeiros bytes do arquivo, para conferir a assinatura do formato. */
    byte[] lerInicio(String chave, int bytes);

    void apagar(String chave);

    void apagar(Collection<String> chaves);

    record UrlAssinada(String url, String metodo, Map<String, String> cabecalhos, Instant expiraEm) {}

    record Metadados(String contentType, long tamanhoBytes) {}
}
