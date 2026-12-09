package br.edu.ifpb.es.daw.storage;

import br.edu.ifpb.es.daw.config.AppEnv;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * ObjectStorageService pelo protocolo S3 (AWS SDK v2), com endpointOverride,
 * path-style e assinatura SigV4: serve para Supabase Storage, AWS ou MinIO.
 *
 * Variáveis: S3_ENDPOINT, S3_REGION, S3_ACCESS_KEY, S3_SECRET_KEY, S3_BUCKET.
 * As chaves de acesso têm poder total sobre os buckets (no Supabase elas
 * ignoram as políticas do Storage): ficam só no servidor e nunca aparecem em
 * resposta, log ou mensagem de erro.
 */
public class S3ObjectStorageService implements ObjectStorageService {

    private static final Logger LOG = LoggerFactory.getLogger(S3ObjectStorageService.class);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public S3ObjectStorageService(String endpoint, String regiao, String chaveAcesso, String segredo,
                                  String bucket) {
        this.bucket = bucket;
        if (vazio(endpoint) || vazio(chaveAcesso) || vazio(segredo) || vazio(bucket)) {
            LOG.info("S3_* não configuradas: upload de imagens desligado");
            this.s3 = null;
            this.presigner = null;
            return;
        }
        URI uri = URI.create(endpoint.trim());
        Region region = Region.of(vazio(regiao) ? "us-east-1" : regiao.trim());
        StaticCredentialsProvider credenciais =
                StaticCredentialsProvider.create(AwsBasicCredentials.create(chaveAcesso.trim(), segredo.trim()));
        S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();

        this.s3 = S3Client.builder()
                .endpointOverride(uri)
                .region(region)
                .credentialsProvider(credenciais)
                .serviceConfiguration(pathStyle)
                // Checksums só quando a operação exige: provedores S3-compatíveis nem sempre os aceitam.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(2))
                        .socketTimeout(Duration.ofSeconds(5)))
                .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(10)))
                .build();
        this.presigner = S3Presigner.builder()
                .endpointOverride(uri)
                .region(region)
                .credentialsProvider(credenciais)
                .serviceConfiguration(pathStyle)
                .build();
    }

    public static S3ObjectStorageService doAmbiente(String bucketPadrao) {
        String bucket = vazio(bucketPadrao) ? AppEnv.get("S3_BUCKET") : bucketPadrao;
        return new S3ObjectStorageService(AppEnv.get("S3_ENDPOINT"), AppEnv.get("S3_REGION"),
                AppEnv.get("S3_ACCESS_KEY"), AppEnv.get("S3_SECRET_KEY"), bucket);
    }

    @Override
    public boolean ativo() {
        return s3 != null;
    }

    public String bucket() {
        return bucket;
    }

    @Override
    public UrlAssinada urlDeEnvio(String chave, String contentType, Duration validade) {
        exigirAtivo();
        PresignedPutObjectRequest assinada = presigner.presignPutObject(r -> r
                .signatureDuration(validade)
                .putObjectRequest(p -> p.bucket(bucket).key(chave).contentType(contentType)));
        return new UrlAssinada(assinada.url().toString(), "PUT", cabecalhos(assinada.signedHeaders()),
                assinada.expiration());
    }

    @Override
    public UrlAssinada urlDeLeitura(String chave, Duration validade) {
        exigirAtivo();
        PresignedGetObjectRequest assinada = presigner.presignGetObject(r -> r
                .signatureDuration(validade)
                .getObjectRequest(g -> g.bucket(bucket).key(chave)));
        return new UrlAssinada(assinada.url().toString(), "GET", Map.of(), assinada.expiration());
    }

    @Override
    public Optional<Metadados> metadados(String chave) {
        exigirAtivo();
        try {
            HeadObjectResponse head = s3.headObject(h -> h.bucket(bucket).key(chave));
            return Optional.of(new Metadados(head.contentType(), head.contentLength()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    @Override
    public byte[] lerInicio(String chave, int bytes) {
        exigirAtivo();
        return s3.getObjectAsBytes(g -> g.bucket(bucket).key(chave).range("bytes=0-" + (bytes - 1)))
                .asByteArray();
    }

    @Override
    public void apagar(String chave) {
        exigirAtivo();
        s3.deleteObject(d -> d.bucket(bucket).key(chave));
    }

    @Override
    public void apagar(Collection<String> chaves) {
        if (chaves.isEmpty()) {
            return;
        }
        exigirAtivo();
        List<ObjectIdentifier> ids = new ArrayList<>();
        for (String chave : chaves) {
            ids.add(ObjectIdentifier.builder().key(chave).build());
        }
        s3.deleteObjects(DeleteObjectsRequest.builder().bucket(bucket)
                .delete(Delete.builder().objects(ids).quiet(true).build()).build());
    }

    /** Lista as chaves com um prefixo. Usado pelos testes para limpar o bucket. */
    public List<String> listar(String prefixo) {
        exigirAtivo();
        return s3.listObjectsV2Paginator(l -> l.bucket(bucket).prefix(prefixo)).contents().stream()
                .map(o -> o.key()).toList();
    }

    private static Map<String, String> cabecalhos(Map<String, List<String>> assinados) {
        Map<String, String> resultado = new LinkedHashMap<>();
        assinados.forEach((nome, valores) -> {
            if (!"host".equalsIgnoreCase(nome)) {
                resultado.put(nome, String.join(",", valores));
            }
        });
        return resultado;
    }

    private void exigirAtivo() {
        if (s3 == null) {
            throw new IllegalStateException("Object store não configurado");
        }
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    @PreDestroy
    public void fechar() {
        if (s3 != null) {
            s3.close();
            presigner.close();
        }
    }
}
