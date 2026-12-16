package app.gestaoIAWpp.conversa;

import java.util.List;

/** O quadro de conversas da empresa: uma coluna por estado ativo, cada uma da última mensagem mais recente para a mais antiga. */
public record Quadro(List<ConversaNoQuadro> aguardandoHumano, List<ConversaNoQuadro> humano,
        List<ConversaNoQuadro> bot) {
}
