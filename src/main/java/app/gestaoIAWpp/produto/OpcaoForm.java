package app.gestaoIAWpp.produto;

import java.util.List;

/** Uma opção do produto (ex.: Cor) com os textos dos seus valores; a ordem da lista é a posição (RN05). */
public record OpcaoForm(String nome, List<String> valores) {
}
