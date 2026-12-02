package app.gestaoIAWpp.conhecimento;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Divide o Markdown de um documento em uma seção por título (RN07 itens 1 a 3): cada seção com conteúdo vira um
 * trecho, cujo texto leva o prefixo da RN08. Função pura, sem estado.
 */
@Component
class DivisorDeTrechos {

    private static final Pattern TITULO = Pattern.compile("^(#{1,6}) +(\\S.*)$");
    private static final int NIVEIS = 6;

    List<TrechoDividido> dividir(String titulo, String texto) {
        List<TrechoDividido> trechos = new ArrayList<>();
        String[] titulos = new String[NIVEIS];
        List<String> linhas = new ArrayList<>();
        String secao = "";
        for (String linha : texto.split("\\R")) {
            Matcher tituloDeSecao = TITULO.matcher(linha);
            if (tituloDeSecao.matches()) {
                fecharSecao(titulo, secao, linhas, trechos);
                linhas.clear();
                registrarTitulo(titulos, tituloDeSecao.group(1).length(), tituloDeSecao.group(2).strip());
                secao = caminho(titulos);
            } else {
                linhas.add(linha);
            }
        }
        fecharSecao(titulo, secao, linhas, trechos);
        return trechos;
    }

    private static void registrarTitulo(String[] titulos, int nivel, String texto) {
        titulos[nivel - 1] = texto;
        Arrays.fill(titulos, nivel, NIVEIS, null);
    }

    private static String caminho(String[] titulos) {
        return Arrays.stream(titulos).filter(Objects::nonNull).reduce((pai, filho) -> pai + " > " + filho).orElse("");
    }

    private static void fecharSecao(String titulo, String secao, List<String> linhas, List<TrechoDividido> trechos) {
        String conteudo = String.join("\n", linhas).strip();
        if (conteudo.isEmpty()) {
            return;
        }
        String prefixo = secao.isEmpty() ? titulo : titulo + " > " + secao;
        trechos.add(new TrechoDividido(trechos.size(), secao, prefixo + "\n\n" + conteudo));
    }
}
