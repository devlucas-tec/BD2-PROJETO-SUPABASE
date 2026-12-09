package br.edu.ifpb.es.daw.api;

import br.edu.ifpb.es.daw.api.dto.AuthDTOs.CadastroClienteRequest;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.CadastroVendedorRequest;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.LoginRequest;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.LoginResponse;
import br.edu.ifpb.es.daw.api.dto.AuthDTOs.UsuarioCriadoResponse;
import br.edu.ifpb.es.daw.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Autenticação", description = "Login com JWT e cadastro público de clientes e vendedores")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/auth/login")
    @Operation(summary = "Confere a senha (BCrypt) e devolve um JWT válido por 2 horas")
    public LoginResponse login(@RequestBody @Valid LoginRequest req) {
        return service.login(req.email(), req.senha());
    }

    @PostMapping("/clientes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastro público de cliente")
    public UsuarioCriadoResponse cadastrarCliente(@RequestBody @Valid CadastroClienteRequest req) {
        return service.cadastrarCliente(req);
    }

    @PostMapping("/vendedores")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastro público de vendedor")
    public UsuarioCriadoResponse cadastrarVendedor(@RequestBody @Valid CadastroVendedorRequest req) {
        return service.cadastrarVendedor(req);
    }
}
