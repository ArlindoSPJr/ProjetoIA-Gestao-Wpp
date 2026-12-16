package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;

/** A última mensagem da conversa, de qualquer autor, como o quadro e o detalhe a mostram. */
public record UltimaMensagem(String texto, AutorMensagem autor, OffsetDateTime criadoEm) {
}
