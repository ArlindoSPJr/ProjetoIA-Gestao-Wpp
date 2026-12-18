package app.gestaoIAWpp.produto;

import java.text.Normalizer;

/** Forma comparável de um texto: a mesma regra para a busca do bot, o nome da categoria e (adiante) o catálogo. */
final class Normalizacao {

    private Normalizacao() {
    }

    /** Minúsculas, sem acento e sem espaços nas pontas; nulo vira vazio. */
    static String semAcento(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").trim();
    }

    /** {@link #semAcento} com os espaços internos reduzidos a um: a chave de unicidade do nome (RN01). */
    static String chave(String texto) {
        return semAcento(texto).replaceAll("\\s+", " ");
    }
}
