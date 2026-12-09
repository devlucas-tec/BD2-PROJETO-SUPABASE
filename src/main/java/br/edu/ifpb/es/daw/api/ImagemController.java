package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ConfirmacaoImagemRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.EnvioImagemRequest;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.EnvioImagemResponse;
import br.edu.ifpb.es.daw.api.dto.CatalogoDTOs.ImagemResponse;
import br.edu.ifpb.es.daw.service.ImagemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Imagens de produto", description = "Upload direto para o object store com URLs pré-assinadas (S3)")
public class ImagemController {

    private final ImagemService service;

    public ImagemController(ImagemService service) {
        this.service = service;
    }

    @PostMapping("/produtos/{id}/imagens/upload-url")
    @Operation(summary = "1. Pede uma URL de PUT (10 min) para enviar JPEG, PNG ou WebP de até 5 MB",
            description = "Envie o arquivo com o método e os cabeçalhos devolvidos, depois confirme a chave.")
    public EnvioImagemResponse urlDeEnvio(@PathVariable Long id, @RequestBody @Valid EnvioImagemRequest req) {
        return service.pedirEnvio(id, req);
    }

    @PostMapping("/produtos/{id}/imagens")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "2. Confirma o arquivo enviado (tipo, tamanho e conteúdo conferidos no bucket)")
    public ImagemResponse confirmar(@PathVariable Long id, @RequestBody @Valid ConfirmacaoImagemRequest req) {
        return service.confirmar(id, req.chave());
    }

    @GetMapping("/produtos/{id}/imagens")
    @Operation(summary = "Imagens do produto com URLs de leitura válidas por 1 hora")
    public List<ImagemResponse> listar(@PathVariable Long id) {
        return service.listar(id);
    }

    @DeleteMapping("/produtos/{id}/imagens/{idImagem}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a imagem: metadado e arquivo no bucket")
    public void remover(@PathVariable Long id, @PathVariable Long idImagem) {
        service.remover(id, idImagem);
    }
}
