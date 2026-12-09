package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.CategoriaResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoCriacaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoEdicaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.dao.Pagina;
import br.edu.ifpb.es.daw.dao.ProdutoDAO;
import br.edu.ifpb.es.daw.service.CatalogoService;
import br.edu.ifpb.es.daw.service.Consulta;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Catálogo", description = "Categorias e produtos: leitura pública, escrita do vendedor dono ou ADMIN")
public class CatalogoController {

    private final CatalogoService service;

    public CatalogoController(CatalogoService service) {
        this.service = service;
    }

    @GetMapping("/categorias")
    @Operation(summary = "Lista as categorias")
    public List<CategoriaResponse> categorias() {
        return service.listarCategorias();
    }

    @GetMapping("/produtos")
    @Operation(summary = "Vitrine paginada (size padrão 20, máximo 50; ordem=recentes|preco)",
            description = "Cópia recente em cache por 60 s (X-Cache). Se o banco falhar, devolve a última "
                    + "cópia com X-Data-Stale: true e Warning; sem cópia, 503.")
    public ResponseEntity<Pagina<ProdutoResponse>> produtos(@RequestParam(required = false) Long categoria,
                                                            @RequestParam(required = false) Long vendedor,
                                                            @RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "20") int size,
                                                            @RequestParam(defaultValue = "recentes") String ordem) {
        return responder(service.listarProdutos(categoria, vendedor, page, size, ordem(ordem)));
    }

    @GetMapping("/produtos/{id}")
    @Operation(summary = "Detalhe de um produto (cache-aside, cabeçalho X-Cache: HIT ou MISS)")
    public ResponseEntity<ProdutoResponse> produto(@PathVariable Long id) {
        return responder(service.consultarProduto(id));
    }

    private static ProdutoDAO.OrdemVitrine ordem(String valor) {
        return switch (valor.toLowerCase()) {
            case "recentes" -> ProdutoDAO.OrdemVitrine.RECENTES;
            case "preco" -> ProdutoDAO.OrdemVitrine.PRECO;
            default -> throw new IllegalArgumentException("ordem deve ser recentes ou preco");
        };
    }

    /** X-Cache para a demonstração; X-Data-Stale e Warning quando a cópia veio da reserva. */
    static <T> ResponseEntity<T> responder(Consulta<T> consulta) {
        ResponseEntity.BodyBuilder resposta = ResponseEntity.ok()
                .header("X-Cache", consulta.origem() == Consulta.Origem.BANCO ? "MISS" : "HIT");
        if (consulta.origem() != Consulta.Origem.BANCO) {
            resposta.header("Age", String.valueOf(consulta.idadeSegundos()));
        }
        if (consulta.origem() == Consulta.Origem.RESERVA) {
            resposta.header("X-Data-Stale", "true")
                    .header("Warning", "110 - \"Resposta desatualizada: banco indisponivel\"");
        }
        return resposta.body(consulta.valor());
    }

    @PostMapping("/produtos")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra produto (VENDEDOR na própria loja, ou ADMIN informando idVendedor)")
    public ProdutoResponse criar(@RequestBody @Valid ProdutoCriacaoRequest req) {
        return service.criarProduto(req);
    }

    @PutMapping("/produtos/{id}")
    @Operation(summary = "Edita produto (vendedor dono ou ADMIN)")
    public ProdutoResponse editar(@PathVariable Long id, @RequestBody @Valid ProdutoEdicaoRequest req) {
        return service.editarProduto(id, req);
    }

    @DeleteMapping("/produtos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove produto (vendedor dono ou ADMIN)")
    public void remover(@PathVariable Long id) {
        service.removerProduto(id);
    }
}
