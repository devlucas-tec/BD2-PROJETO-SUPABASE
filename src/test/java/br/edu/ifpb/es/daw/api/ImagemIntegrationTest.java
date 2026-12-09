package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.ApiTestSupport.Conta;
import br.edu.ifpb.es.daw.dao.CategoriaDAO;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.dao.VendedorDAO;
import br.edu.ifpb.es.daw.dao.impl.CategoriaDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.ProdutoDAOImpl;
import br.edu.ifpb.es.daw.dao.impl.VendedorDAOImpl;
import br.edu.ifpb.es.daw.entities.Categoria;
import br.edu.ifpb.es.daw.entities.Vendedor;
import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import br.edu.ifpb.es.daw.storage.ObjectStorageService;
import br.edu.ifpb.es.daw.storage.S3ObjectStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static br.edu.ifpb.es.daw.api.ApiTestSupport.comJson;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.como;
import static br.edu.ifpb.es.daw.api.ApiTestSupport.json;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Issue #41 de ponta a ponta: API, PostgreSQL e um object store S3 real
 * (MinIO local ou Supabase Storage), sempre no bucket produtos-imagens-test.
 * Pulada sem S3_* configuradas ou sem 20_produto_imagem.sql aplicado.
 */
@SpringBootTest(properties = "s3.bucket=produtos-imagens-test")
@AutoConfigureMockMvc
class ImagemIntegrationTest {

    private static final CategoriaDAO CATEGORIA_DAO = new CategoriaDAOImpl();
    private static final ProdutoDAO PRODUTO_DAO = new ProdutoDAOImpl();
    private static final VendedorDAO VENDEDOR_DAO = new VendedorDAOImpl();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Set<String> RESTRITOS = Set.of("host", "content-length", "connection", "expect");

    private static final byte[] PNG = png(200);

    private static Categoria categoria;
    private static final List<Long> VENDEDORES = Collections.synchronizedList(new ArrayList<>());
    private static final List<Long> CLIENTES = Collections.synchronizedList(new ArrayList<>());
    private final List<Long> produtosDoTeste = new ArrayList<>();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectStorageService storage;

    static byte[] png(int tamanho) {
        byte[] b = new byte[tamanho];
        byte[] assinatura = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        System.arraycopy(assinatura, 0, b, 0, assinatura.length);
        return b;
    }

    @BeforeAll
    static void preparar() {
        ApiTestSupport.exigirBanco("public.produto_imagem", "src/main/sql/20_produto_imagem.sql");
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            categoria = new Categoria();
            categoria.setNome("Categoria imagens " + ApiTestSupport.sufixo());
            CATEGORIA_DAO.save(categoria);
        });
    }

    @BeforeEach
    void exigirStorage() {
        Assumptions.assumeTrue(storage.ativo(), "Sem S3_*: teste de imagens pulado");
        S3ObjectStorageService s3 = (S3ObjectStorageService) storage;
        assertEquals("produtos-imagens-test", s3.bucket(), "os testes só podem usar o bucket de testes");
        try {
            s3.listar("produtos/");
        } catch (RuntimeException e) {
            Assumptions.abort("Object store inacessível: " + e.getClass().getSimpleName());
        }
    }

    /** Remove do bucket de testes tudo o que os produtos deste teste criaram. */
    @AfterEach
    void limparBucket() {
        if (!storage.ativo()) {
            return;
        }
        S3ObjectStorageService s3 = (S3ObjectStorageService) storage;
        for (Long id : produtosDoTeste) {
            List<String> sobras = s3.listar("produtos/" + id + "/");
            if (!sobras.isEmpty()) {
                s3.apagar(sobras);
            }
        }
    }

    @AfterAll
    static void limpar() {
        if (categoria == null) {
            return;
        }
        JwtAuthenticationFilter.executeAuthenticated(0L, "ADMIN", () -> {
            for (Long id : CLIENTES) {
                br.edu.ifpb.es.daw.entities.Cliente c = new br.edu.ifpb.es.daw.entities.Cliente();
                c.setId(id);
                new br.edu.ifpb.es.daw.dao.impl.ClienteDAOImpl().delete(c);
            }
            for (Long id : VENDEDORES) {
                PRODUTO_DAO.findByVendedor(id).forEach(PRODUTO_DAO::delete);
                Vendedor v = new Vendedor();
                v.setId(id);
                VENDEDOR_DAO.delete(v);
            }
            CATEGORIA_DAO.delete(categoria);
        });
    }

    // ---------- apoio ----------

    private Conta vendedor(String rotulo) throws Exception {
        Conta v = ApiTestSupport.novoVendedor(mvc, rotulo);
        VENDEDORES.add(v.id());
        return v;
    }

    private long produto(Conta dono) throws Exception {
        String corpo = "{\"nome\":\"Com imagem\",\"preco\":10.00,\"estoque\":1,\"idCategoria\":"
                + categoria.getId() + "}";
        long id = json(mvc.perform(como(comJson(post("/produtos"), corpo), dono.token()))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
        produtosDoTeste.add(id);
        return id;
    }

    private JsonNode pedirEnvio(Conta quem, long produto, String tipo, long tamanho, int statusEsperado)
            throws Exception {
        return json(mvc.perform(como(comJson(post("/produtos/" + produto + "/imagens/upload-url"),
                        "{\"contentType\":\"" + tipo + "\",\"tamanhoBytes\":" + tamanho + "}"), quem.token()))
                .andExpect(status().is(statusEsperado)).andReturn());
    }

    private int enviar(JsonNode envio, byte[] conteudo) throws Exception {
        HttpRequest.Builder put = HttpRequest.newBuilder(URI.create(envio.get("url").asText()))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(conteudo));
        for (Iterator<Map.Entry<String, JsonNode>> it = envio.get("cabecalhos").fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> h = it.next();
            if (!RESTRITOS.contains(h.getKey().toLowerCase())) {
                put.header(h.getKey(), h.getValue().asText());
            }
        }
        return HTTP.send(put.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private JsonNode confirmar(Conta quem, long produto, String chave, int statusEsperado) throws Exception {
        return json(mvc.perform(como(comJson(post("/produtos/" + produto + "/imagens"),
                        "{\"chave\":\"" + chave + "\"}"), quem.token()))
                .andExpect(status().is(statusEsperado)).andReturn());
    }

    private JsonNode imagemCompleta(Conta dono, long produto) throws Exception {
        JsonNode envio = pedirEnvio(dono, produto, "image/png", PNG.length, 200);
        assertEquals(200, enviar(envio, PNG));
        return confirmar(dono, produto, envio.get("chave").asText(), 201);
    }

    private static HttpResponse<byte[]> baixar(String url) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    // ---------- testes ----------

    @Test
    @DisplayName("fluxo completo: URL de envio, PUT direto, confirmação e leitura por URL assinada")
    void fluxoCompleto() throws Exception {
        Conta dono = vendedor("img");
        long produto = produto(dono);

        JsonNode envio = pedirEnvio(dono, produto, "image/png", PNG.length, 200);
        String chave = envio.get("chave").asText();
        assertTrue(chave.matches("produtos/" + produto + "/[0-9a-f-]{36}\\.png"), chave);
        assertEquals("PUT", envio.get("metodo").asText());
        assertEquals(200, enviar(envio, PNG));

        JsonNode imagem = confirmar(dono, produto, chave, 201);
        assertEquals("image/png", imagem.get("contentType").asText());
        assertEquals(PNG.length, imagem.get("tamanhoBytes").asLong());

        // O detalhe traz a URL de leitura; ela baixa exatamente o arquivo enviado.
        JsonNode detalhe = json(mvc.perform(get("/produtos/" + produto)).andExpect(status().isOk()).andReturn());
        String url = detalhe.get("imagens").get(0).get("url").asText();
        assertTrue(url.contains("X-Amz-Signature"), url);
        HttpResponse<byte[]> baixado = baixar(url);
        assertEquals(200, baixado.statusCode());
        assertArrayEquals(PNG, baixado.body());

        // Segunda leitura vem do cache e ainda traz uma URL assinada válida.
        JsonNode doCache = json(mvc.perform(get("/produtos/" + produto)).andReturn());
        assertEquals(200, baixar(doCache.get("imagens").get(0).get("url").asText()).statusCode());

        // Sem assinatura o bucket privado recusa.
        String semAssinatura = url.substring(0, url.indexOf('?'));
        assertEquals(403, baixar(semAssinatura).statusCode());
    }

    @Test
    @DisplayName("tipo não aceito ou acima de 5 MB é recusado antes de qualquer URL")
    void validacaoNoPedido() throws Exception {
        Conta dono = vendedor("imgval");
        long produto = produto(dono);
        pedirEnvio(dono, produto, "image/gif", 10, 400);
        pedirEnvio(dono, produto, "application/pdf", 10, 400);
        pedirEnvio(dono, produto, "image/png", 5L * 1024 * 1024 + 1, 400);
    }

    @Test
    @DisplayName("conteúdo que não é imagem ou maior que 5 MB é rejeitado e apagado do bucket")
    void arquivoInvalidoNaoFica() throws Exception {
        Conta dono = vendedor("imgfalsa");
        long produto = produto(dono);
        S3ObjectStorageService s3 = (S3ObjectStorageService) storage;

        JsonNode envio = pedirEnvio(dono, produto, "image/png", 30, 200);
        assertEquals(200, enviar(envio, "isto nao e uma imagem png!!".getBytes(StandardCharsets.UTF_8)));
        String chave = envio.get("chave").asText();
        assertTrue(s3.metadados(chave).isPresent());
        confirmar(dono, produto, chave, 422);
        assertFalse(s3.metadados(chave).isPresent(), "arquivo inválido deveria ter sido apagado");

        // A URL foi pedida para um arquivo pequeno, mas o cliente manda 6 MB. A assinatura não cobre o
        // tamanho: um bucket com limite (Supabase com 5 MB) recusa o envio com 413; um bucket sem limite
        // (MinIO local) aceita, e a confirmação rejeita e apaga o arquivo.
        JsonNode grande = pedirEnvio(dono, produto, "image/png", 100, 200);
        int statusEnvio = enviar(grande, png(6 * 1024 * 1024));
        assertTrue(statusEnvio == 200 || statusEnvio == 413, "envio de 6 MB respondeu " + statusEnvio);
        if (statusEnvio == 200) {
            confirmar(dono, produto, grande.get("chave").asText(), 422);
        }
        assertFalse(s3.metadados(grande.get("chave").asText()).isPresent());

        mvc.perform(get("/produtos/" + produto + "/imagens")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("outro vendedor e cliente recebem 403; chave de outro produto é 400; arquivo não enviado é 422")
    void acesso() throws Exception {
        Conta dono = vendedor("imgdono");
        Conta outro = vendedor("imgoutro");
        Conta cliente = ApiTestSupport.novoCliente(mvc, "img");
        CLIENTES.add(cliente.id());
        long produto = produto(dono);
        long produtoDoOutro = produto(outro);

        pedirEnvio(outro, produto, "image/png", 10, 403);
        pedirEnvio(cliente, produto, "image/png", 10, 403);
        mvc.perform(comJson(post("/produtos/" + produto + "/imagens/upload-url"),
                "{\"contentType\":\"image/png\",\"tamanhoBytes\":10}")).andExpect(status().isUnauthorized());

        JsonNode imagem = imagemCompleta(dono, produto);
        mvc.perform(como(delete("/produtos/" + produto + "/imagens/" + imagem.get("id").asLong()), outro.token()))
                .andExpect(status().isForbidden());

        // Chave válida de outro produto não pode ser confirmada neste.
        JsonNode envioOutro = pedirEnvio(outro, produtoDoOutro, "image/png", PNG.length, 200);
        confirmar(dono, produto, envioOutro.get("chave").asText(), 400);
        confirmar(dono, produto, "produtos/" + produto + "/../../segredo.png", 400);
        // Chave no formato certo, mas nada foi enviado.
        confirmar(dono, produto, "produtos/" + produto + "/00000000-0000-0000-0000-000000000000.png", 422);
    }

    @Test
    @DisplayName("no máximo 5 imagens por produto; remover apaga metadado e arquivo")
    void limiteERemocao() throws Exception {
        Conta dono = vendedor("imglimite");
        long produto = produto(dono);
        S3ObjectStorageService s3 = (S3ObjectStorageService) storage;

        List<JsonNode> imagens = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            imagens.add(imagemCompleta(dono, produto));
        }
        pedirEnvio(dono, produto, "image/png", PNG.length, 422);

        String chave = imagens.get(0).get("chave").asText();
        mvc.perform(como(delete("/produtos/" + produto + "/imagens/" + imagens.get(0).get("id").asLong()),
                dono.token())).andExpect(status().isNoContent());
        assertFalse(s3.metadados(chave).isPresent());
        mvc.perform(get("/produtos/" + produto + "/imagens")).andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    @DisplayName("apagar o produto remove os arquivos do bucket")
    void apagarProdutoLimpaBucket() throws Exception {
        Conta dono = vendedor("imgdel");
        long produto = produto(dono);
        S3ObjectStorageService s3 = (S3ObjectStorageService) storage;
        imagemCompleta(dono, produto);
        imagemCompleta(dono, produto);
        assertEquals(2, s3.listar("produtos/" + produto + "/").size());

        mvc.perform(como(delete("/produtos/" + produto), dono.token())).andExpect(status().isNoContent());

        assertEquals(List.of(), s3.listar("produtos/" + produto + "/"));
        mvc.perform(get("/produtos/" + produto)).andExpect(status().isNotFound());
    }
}
