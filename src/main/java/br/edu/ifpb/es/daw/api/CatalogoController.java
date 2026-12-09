package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.CategoriaResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoCriacaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoEdicaoRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ProdutoResponse;
import br.edu.ifpb.es.daw.dao.Pagina;
import br.edu.ifpb.es.daw.service.CatalogoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
    @Operation(summary = "Vitrine paginada (size padrão 20, máximo 50)")
    public Pagina<ProdutoResponse> produtos(@RequestParam(required = false) Long categoria,
                                            @RequestParam(required = false) Long vendedor,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.listarProdutos(categoria, vendedor, page, size);
    }

    @GetMapping("/produtos/{id}")
    @Operation(summary = "Detalhe de um produto")
    public ProdutoResponse produto(@PathVariable Long id) {
        return service.buscarProduto(id);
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
