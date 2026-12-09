package br.edu.ifpb.es.daw;

import br.edu.ifpb.es.daw.security.JwtService;
import br.edu.ifpb.es.daw.security.TokenInvalidoException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #37: emissão e validação do JWT, sem banco. */
class JwtServiceTest {

    private static final String SEGREDO = "segredo-de-teste-com-mais-de-32-bytes-0123456789";
    private static final Instant AGORA = Instant.parse("2026-01-10T12:00:00Z");

    private JwtService servico(Instant instante) {
        return new JwtService(SEGREDO, Duration.ofHours(2), Clock.fixed(instante, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Token emitido traz sub, role e validade de 2 horas")
    void emiteEValida() {
        JwtService jwt = servico(AGORA);
        JwtService.Token token = jwt.emitir(42L, "CLIENTE");

        JwtService.Identidade id = jwt.validar(token.valor());
        assertEquals(42L, id.usuarioId());
        assertEquals("CLIENTE", id.role());
        assertEquals(AGORA.plus(Duration.ofHours(2)), token.expiraEm());
    }

    @Test
    @DisplayName("Token expirado é recusado")
    void recusaExpirado() {
        String token = servico(AGORA).emitir(1L, "ADMIN").valor();
        JwtService depois = servico(AGORA.plus(Duration.ofHours(2)).plusSeconds(1));
        assertThrows(TokenInvalidoException.class, () -> depois.validar(token));
    }

    @Test
    @DisplayName("Token com payload adulterado é recusado")
    void recusaAdulterado() {
        JwtService jwt = servico(AGORA);
        String[] partes = jwt.emitir(7L, "CLIENTE").valor().split("[.]");
        String payload = new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8)
                .replace("CLIENTE", "ADMIN");
        String adulterado = partes[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + partes[2];
        assertThrows(TokenInvalidoException.class, () -> jwt.validar(adulterado));
    }

    @Test
    @DisplayName("Token sem assinatura (alg none) é recusado")
    void recusaSemAssinatura() {
        String semAssinatura = Jwts.builder().subject("1").claim("role", "ADMIN")
                .expiration(java.util.Date.from(AGORA.plusSeconds(60))).compact();
        assertThrows(TokenInvalidoException.class, () -> servico(AGORA).validar(semAssinatura));
    }

    @Test
    @DisplayName("Token assinado com outra chave é recusado")
    void recusaOutraChave() {
        JwtService outro = new JwtService("outro-segredo-tambem-com-mais-de-32-bytes-xyz",
                Duration.ofHours(2), Clock.fixed(AGORA, ZoneOffset.UTC));
        String token = outro.emitir(1L, "ADMIN").valor();
        assertThrows(TokenInvalidoException.class, () -> servico(AGORA).validar(token));
    }

    @Test
    @DisplayName("Papel desconhecido no token é recusado")
    void recusaPapelDesconhecido() {
        JwtService jwt = servico(AGORA);
        String token = jwt.emitir(1L, "SUPERUSUARIO").valor();
        assertThrows(TokenInvalidoException.class, () -> jwt.validar(token));
    }

    @Test
    @DisplayName("Chave curta impede a aplicação de subir")
    void exigeChaveLonga() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new JwtService("curta", Duration.ofHours(2), Clock.systemUTC()));
        assertTrue(e.getMessage().contains("JWT_SECRET"));
    }
}
