package app.gestaoIAWpp.conversa;

import java.util.List;

/** O quadro de conversas da empresa: uma coluna por estado ativo, já na ordem de exibição (RN01 da spec das correções: última mensagem mais recente primeiro). */
public record Quadro(List<ConversaNoQuadro> aguardandoHumano, List<ConversaNoQuadro> humano,
        List<ConversaNoQuadro> bot) {
}
