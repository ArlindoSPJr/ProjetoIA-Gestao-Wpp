package app.gestaoIAWpp.produto;

import java.util.List;
import java.util.UUID;

/** Uma opção do produto (ex.: Cor) com os valores na ordem da posição. */
public record OpcaoDetalhe(UUID id, String nome, List<Valor> valores) {

    /** Um valor da opção (ex.: Preta). */
    public record Valor(UUID id, String valor) {
    }
}
