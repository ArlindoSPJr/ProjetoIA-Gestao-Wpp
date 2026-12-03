package app.gestaoIAWpp.conhecimento;

import java.util.Arrays;
import java.util.Optional;

/**
 * Tipos de arquivo aceitos na preparação de documento (RN01). O tipo vem dos primeiros bytes do arquivo; o nome e a
 * extensão são ignorados.
 */
enum TipoArquivo {

    PDF("application/pdf", 0x25, 0x50, 0x44, 0x46, 0x2D),
    PNG("image/png", 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
    JPEG("image/jpeg", 0xFF, 0xD8, 0xFF);

    private final String tipoMime;
    private final byte[] assinatura;

    TipoArquivo(String tipoMime, int... assinatura) {
        this.tipoMime = tipoMime;
        this.assinatura = new byte[assinatura.length];
        for (int i = 0; i < assinatura.length; i++) {
            this.assinatura[i] = (byte) assinatura[i];
        }
    }

    String tipoMime() {
        return tipoMime;
    }

    /** Devolve o tipo cuja assinatura abre o arquivo, ou vazio se nenhuma bate (inclusive arquivo curto demais). */
    static Optional<TipoArquivo> detectar(byte[] bytes) {
        return Arrays.stream(values()).filter(tipo -> tipo.abre(bytes)).findFirst();
    }

    private boolean abre(byte[] bytes) {
        return bytes.length >= assinatura.length
                && Arrays.equals(bytes, 0, assinatura.length, assinatura, 0, assinatura.length);
    }
}
