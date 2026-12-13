package app.gestaoIAWpp.ai;

import java.util.List;

/**
 * @param texto     a resposta que vai ao cliente
 * @param iteracoes cada chamada à API do turno, com finish reason, tokens e tools pedidas (para o simulador)
 * @param fallback  o turno não terminou bem e {@code texto} é a mensagem de fallback
 */
public record AgenteResponse(String texto, List<IteracaoTurnoResponse> iteracoes, boolean fallback) {
}
