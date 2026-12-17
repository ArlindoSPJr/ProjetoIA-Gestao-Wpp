package app.gestaoIAWpp.cliente;

import java.util.UUID;
import java.util.stream.Stream;

/** Visão do cliente que sai do pacote {@code cliente}; a entidade {@link Cliente} não vaza. */
public record ClienteResumo(UUID id, String userId, String telefone, String nome, String nomePerfil) {

    /** O nome que o atendente lê: nome, depois nome do perfil, depois telefone; texto em branco conta como ausente. */
    public String nomeExibido() {
        return Stream.of(nome, nomePerfil).filter(texto -> texto != null && !texto.isBlank())
                .findFirst().orElse(telefone);
    }
}
