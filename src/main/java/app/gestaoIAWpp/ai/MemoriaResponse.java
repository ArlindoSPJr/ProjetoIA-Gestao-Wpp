package app.gestaoIAWpp.ai;

/**
 * O que a página do simulador mostra da memória do agente de um cliente.
 *
 * @param notas          nulo antes da primeira compactação
 * @param turnosLiterais turnos que o modelo ainda recebe palavra por palavra
 * @param tokensExtracao soma das extrações de notas da memória atual
 */
public record MemoriaResponse(Notas notas, int turnosLiterais, TokensExtracao tokensExtracao) {

    public record TokensExtracao(long entrada, long saida) {
    }

    /** Sem cliente ou sem memória: notas nulas e zeros. */
    public static MemoriaResponse vazia() {
        return new MemoriaResponse(null, 0, new TokensExtracao(0, 0));
    }
}
