package br.edu.ifpb.es.daw.security;

import br.edu.ifpb.es.daw.config.AppEnv;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Set;

/**
 * Emissão e validação de JWT assinado com HMAC-SHA256 (issue #37).
 *
 * O token carrega apenas o necessário para o RLS: {@code sub} com o id do
 * usuário e {@code role} com o papel. O papel NUNCA vem do corpo da
 * requisição: o único lugar de onde ele sai é este token, assinado com a
 * chave de JWT_SECRET, que fica só no servidor.
 */
public class JwtService {

    public static final Duration VALIDADE_PADRAO = Duration.ofHours(2);
    private static final Set<String> PAPEIS = Set.of("ADMIN", "CLIENTE", "VENDEDOR");
    private static final int TAMANHO_MINIMO_CHAVE = 32;

    private final SecretKey chave;
    private final Duration validade;
    private final Clock relogio;

    public JwtService(String segredo, Duration validade, Clock relogio) {
        if (segredo == null || segredo.getBytes(StandardCharsets.UTF_8).length < TAMANHO_MINIMO_CHAVE) {
            throw new IllegalStateException(
                    "JWT_SECRET ausente ou curta: defina uma chave com pelo menos 32 bytes no ambiente ou no .env");
        }
        this.chave = Keys.hmacShaKeyFor(segredo.getBytes(StandardCharsets.UTF_8));
        this.validade = validade;
        this.relogio = relogio;
    }

    /** Lê JWT_SECRET e, opcionalmente, JWT_VALIDADE_MINUTOS (padrão: 120). */
    public static JwtService doAmbiente() {
        int minutos = AppEnv.getInt("JWT_VALIDADE_MINUTOS", (int) VALIDADE_PADRAO.toMinutes());
        return new JwtService(AppEnv.get("JWT_SECRET"), Duration.ofMinutes(minutos), Clock.systemUTC());
    }

    public record Token(String valor, Instant expiraEm) {}

    public record Identidade(Long usuarioId, String role) {}

    public Token emitir(Long usuarioId, String role) {
        Instant agora = relogio.instant();
        Instant expira = agora.plus(validade);
        String valor = Jwts.builder()
                .subject(String.valueOf(usuarioId))
                .claim("role", role)
                .issuedAt(Date.from(agora))
                .expiration(Date.from(expira))
                .signWith(chave, Jwts.SIG.HS256)
                .compact();
        return new Token(valor, expira);
    }

    /**
     * Valida assinatura, algoritmo e expiração e devolve a identidade.
     *
     * @throws TokenInvalidoException se o token for adulterado, expirado,
     *                                assinado com outro algoritmo ou não
     *                                trouxer sub e role válidos
     */
    public Identidade validar(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(chave)
                    .clock(() -> Date.from(relogio.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long usuarioId = Long.valueOf(claims.getSubject());
            String role = claims.get("role", String.class);
            if (!PAPEIS.contains(role)) {
                throw new TokenInvalidoException("Papel ausente ou desconhecido no token");
            }
            return new Identidade(usuarioId, role);
        } catch (JwtException | IllegalArgumentException e) {
            throw new TokenInvalidoException("Token inválido ou expirado", e);
        }
    }
}
