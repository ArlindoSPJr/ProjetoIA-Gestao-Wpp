package app.gestaoIAWpp.conhecimento;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Confere se a saída do modelo de estruturação só inseriu linhas de título (RN05): depois de tirar os títulos, a lista
 * de parágrafos tem de ser igual à do original, na mesma ordem. Uma linha de título encerra o parágrafo, então um
 * título no meio de um parágrafo o parte e é recusado. Função pura, sem estado.
 */
@Component
class VerificadorDeEstruturacao {

    boolean preservaOTexto(String original, String estruturado) {
        return paragrafos(original).equals(paragrafos(estruturado));
    }

    private static List<String> paragrafos(String texto) {
        List<String> paragrafos = new ArrayList<>();
        List<String> linhas = new ArrayList<>();
        for (String linha : texto.split("\\R", -1)) {
            if (DivisorDeTrechos.TITULO.matcher(linha).matches()) {
                fecharParagrafo(linhas, paragrafos);
                continue;
            }
            if (linha.isBlank()) {
                fecharParagrafo(linhas, paragrafos);
            } else {
                linhas.add(linha);
            }
        }
        fecharParagrafo(linhas, paragrafos);
        return paragrafos;
    }

    private static void fecharParagrafo(List<String> linhas, List<String> paragrafos) {
        String paragrafo = String.join(" ", linhas).replaceAll("\\s+", " ").strip();
        linhas.clear();
        if (!paragrafo.isEmpty()) {
            paragrafos.add(paragrafo);
        }
    }
}
