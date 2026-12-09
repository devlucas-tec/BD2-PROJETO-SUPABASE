package br.edu.ifpb.es.daw.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDTOs {

    private AuthDTOs() {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String senha) {}

    public record LoginResponse(String token, String tipo, Instant expiraEm, Long usuarioId, String role) {}

    public record CadastroClienteRequest(
            @NotBlank @Size(max = 255) String nome,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String senha,
            @Size(max = 20) String telefone) {}

    public record CadastroVendedorRequest(
            @NotBlank @Size(max = 255) String nome,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String senha,
            @NotBlank @Size(max = 255) String razaoSocial,
            @NotBlank @Size(max = 20) String cnpjCpf) {}

    public record UsuarioCriadoResponse(Long id, String nome, String email, String role) {}
}
