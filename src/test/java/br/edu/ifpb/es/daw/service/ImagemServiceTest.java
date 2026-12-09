package br.edu.ifpb.es.daw.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #41: o Content-Type é só uma declaração; os primeiros bytes decidem. */
class ImagemServiceTest {

    private static final byte[] PNG = Arrays.copyOf(
            new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}, 12);
    private static final byte[] JPEG = Arrays.copyOf(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, 12);
    private static final byte[] WEBP = Arrays.copyOf("RIFF\0\0\0\0WEBP".getBytes(StandardCharsets.ISO_8859_1), 12);
    private static final byte[] TEXTO = "<html>nao e imagem".getBytes(StandardCharsets.UTF_8);

    @Test
    @DisplayName("cada formato só aceita a própria assinatura")
    void assinaturas() {
        assertTrue(ImagemService.assinaturaConfere("image/png", PNG));
        assertTrue(ImagemService.assinaturaConfere("image/jpeg", JPEG));
        assertTrue(ImagemService.assinaturaConfere("image/webp", WEBP));

        assertFalse(ImagemService.assinaturaConfere("image/png", JPEG));
        assertFalse(ImagemService.assinaturaConfere("image/jpeg", PNG));
        assertFalse(ImagemService.assinaturaConfere("image/webp", PNG));
        assertFalse(ImagemService.assinaturaConfere("image/png", TEXTO));
        assertFalse(ImagemService.assinaturaConfere("image/gif", PNG));
        assertFalse(ImagemService.assinaturaConfere("image/png", new byte[3]));
    }

    @Test
    @DisplayName("só JPEG, PNG e WebP, cada um com a sua extensão na chave")
    void tipos() {
        assertEquals("jpg", ImagemService.TIPOS.get("image/jpeg"));
        assertEquals("png", ImagemService.TIPOS.get("image/png"));
        assertEquals("webp", ImagemService.TIPOS.get("image/webp"));
        assertEquals(3, ImagemService.TIPOS.size());
        assertEquals(5L * 1024 * 1024, ImagemService.TAMANHO_MAXIMO);
    }
}
