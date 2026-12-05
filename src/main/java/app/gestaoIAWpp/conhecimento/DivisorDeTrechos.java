package app.gestaoIAWpp.conhecimento;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Divide o Markdown de um documento em uma seção por título (RN07 itens 1 a 3): cada seção com conteúdo vira um
 * trecho, cujo texto leva o prefixo da RN08. A seção cujo conteúdo passa do limite de caracteres é subdividida em
 * grupos de parágrafos que cabem no limite (RN07 itens 4 e 5), cada grupo com o mesmo prefixo; o parágrafo
 * acima do limite é cortado em fim de frase (item 6) e a tabela nunca é cortada. Função pura, sem estado.
 */
@Component
class DivisorDeTrechos {

    static final Pattern TITULO = Pattern.compile("^(#{1,6}) +(\\S.*)$");
    private static final int NIVEIS = 6;
    private static final String SEPARADOR = "\n\n";
    private static final String FIM_DE_FRASE = ".?!";

    private record Bloco(String texto, boolean tabela) {
    }

    List<TrechoDividido> dividir(String titulo, String texto, int maxCaracteres) {
        if (maxCaracteres < 1) {
            throw new IllegalArgumentException("O limite de caracteres do trecho deve ser maior que zero.");
        }
        List<TrechoDividido> trechos = new ArrayList<>();
        String[] titulos = new String[NIVEIS];
        List<String> linhas = new ArrayList<>();
        String secao = "";
        for (String linha : texto.split("\\R")) {
            Matcher tituloDeSecao = TITULO.matcher(linha);
            if (tituloDeSecao.matches()) {
                fecharSecao(titulo, secao, linhas, maxCaracteres, trechos);
                linhas.clear();
                registrarTitulo(titulos, tituloDeSecao.group(1).length(), tituloDeSecao.group(2).strip());
                secao = caminho(titulos);
            } else {
                linhas.add(linha);
            }
        }
        fecharSecao(titulo, secao, linhas, maxCaracteres, trechos);
        return trechos;
    }

    private static void registrarTitulo(String[] titulos, int nivel, String texto) {
        titulos[nivel - 1] = texto;
        Arrays.fill(titulos, nivel, NIVEIS, null);
    }

    private static String caminho(String[] titulos) {
        return Arrays.stream(titulos).filter(Objects::nonNull).reduce((pai, filho) -> pai + " > " + filho).orElse("");
    }

    private static void fecharSecao(
            String titulo, String secao, List<String> linhas, int max, List<TrechoDividido> trechos) {
        String conteudo = String.join("\n", linhas).strip();
        if (conteudo.isEmpty()) {
            return;
        }
        String prefixo = secao.isEmpty() ? titulo : titulo + " > " + secao;
        for (String grupo : grupos(conteudo, max)) {
            trechos.add(new TrechoDividido(trechos.size(), secao, prefixo + SEPARADOR + grupo));
        }
    }

    private static List<String> grupos(String conteudo, int max) {
        if (conteudo.length() <= max) {
            return List.of(conteudo);
        }
        return agrupar(partes(conteudo, max), max);
    }

    private static List<String> partes(String conteudo, int max) {
        return blocos(conteudo).stream()
                .flatMap(bloco -> bloco.tabela() ? Stream.of(bloco.texto()) : cortarParagrafo(bloco.texto(), max).stream())
                .toList();
    }

    private static List<String> cortarParagrafo(String texto, int max) {
        List<String> pecas = new ArrayList<>();
        String resto = texto;
        while (resto.length() > max) {
            int corte = pontoDeCorte(resto, max);
            pecas.add(resto.substring(0, corte).strip());
            resto = resto.substring(corte).stripLeading();
        }
        pecas.add(resto);
        return pecas;
    }

    /** Pré-condição: {@code texto.length() > max}. Devolve o maior fim de frase dentro do limite, ou o próprio limite. */
    private static int pontoDeCorte(String texto, int max) {
        for (int i = max; i > 0; i--) {
            if (texto.charAt(i) == ' ' && FIM_DE_FRASE.indexOf(texto.charAt(i - 1)) >= 0) {
                return i;
            }
        }
        return max;
    }

    private static List<Bloco> blocos(String conteudo) {
        List<Bloco> blocos = new ArrayList<>();
        List<String> atual = new ArrayList<>();
        for (String linha : conteudo.split("\\R")) {
            if (linha.isBlank() || mudouDeTipo(atual, linha)) {
                fecharBloco(atual, blocos);
            }
            if (!linha.isBlank()) {
                atual.add(linha);
            }
        }
        fecharBloco(atual, blocos);
        return blocos;
    }

    private static boolean ehLinhaDeTabela(String linha) {
        return linha.startsWith("|");
    }

    private static boolean mudouDeTipo(List<String> bloco, String linha) {
        return !bloco.isEmpty() && ehLinhaDeTabela(bloco.get(0)) != ehLinhaDeTabela(linha);
    }

    private static void fecharBloco(List<String> linhas, List<Bloco> blocos) {
        if (linhas.isEmpty()) {
            return;
        }
        blocos.add(new Bloco(String.join("\n", linhas).strip(), ehLinhaDeTabela(linhas.get(0))));
        linhas.clear();
    }

    private static List<String> agrupar(List<String> partes, int max) {
        List<String> grupos = new ArrayList<>();
        StringBuilder grupo = new StringBuilder();
        for (String parte : partes) {
            if (grupo.isEmpty()) {
                grupo.append(parte);
            } else if (grupo.length() + SEPARADOR.length() + parte.length() <= max) {
                grupo.append(SEPARADOR).append(parte);
            } else {
                grupos.add(grupo.toString());
                grupo = new StringBuilder(parte);
            }
        }
        if (!grupo.isEmpty()) {
            grupos.add(grupo.toString());
        }
        return grupos;
    }
}
