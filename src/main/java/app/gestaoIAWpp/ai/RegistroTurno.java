package app.gestaoIAWpp.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Registro das iterações de um turno. Um por turno; não é seguro para uso concorrente. */
public final class RegistroTurno {

    public static final String CHAVE = "registroTurno";

    /** Nome da tool que termina a compra: com ela em status OK, a memória do agente é apagada. */
    public static final String FINALIZAR_PEDIDO = "finalizar_pedido";

    private final List<IteracaoTurnoResponse> iteracoes = new ArrayList<>();

    public int iniciarIteracao() {
        int numero = iteracoes.size() + 1;
        iteracoes.add(new IteracaoTurnoResponse(numero, null, 0, 0, 0, 0, List.of(), null));
        return numero;
    }

    public void concluirIteracao(
            String finishReason, long tokensEntrada, long tokensSaida,
            long tokensCacheLido, long tokensCacheGravado, List<ToolPedidaResponse> toolsPedidas) {
        IteracaoTurnoResponse atual = ultima();
        iteracoes.set(iteracoes.size() - 1, new IteracaoTurnoResponse(
                atual.numero(), finishReason, tokensEntrada, tokensSaida,
                tokensCacheLido, tokensCacheGravado, List.copyOf(toolsPedidas), atual.observacao()));
    }

    public void observar(String texto) {
        if (iteracoes.isEmpty()) {
            return;
        }
        IteracaoTurnoResponse atual = ultima();
        iteracoes.set(iteracoes.size() - 1, new IteracaoTurnoResponse(
                atual.numero(), atual.finishReason(), atual.tokensEntrada(), atual.tokensSaida(),
                atual.tokensCacheLido(), atual.tokensCacheGravado(), atual.toolsPedidas(), texto));
    }

    /**
     * Registra o desfecho de uma tool na iteração atual (a última): troca a primeira tool
     * {@code NAO_EXECUTADA} de mesmo nome, então duas chamadas iguais são marcadas na ordem.
     * Sem iteração ou sem correspondência, não faz nada.
     */
    public void registrarExecucao(String nome, StatusTool status, String erro) {
        if (iteracoes.isEmpty()) {
            return;
        }
        IteracaoTurnoResponse atual = ultima();
        List<ToolPedidaResponse> tools = new ArrayList<>(atual.toolsPedidas());
        for (int i = 0; i < tools.size(); i++) {
            ToolPedidaResponse tool = tools.get(i);
            if (tool.status() == StatusTool.NAO_EXECUTADA && tool.nome().equals(nome)) {
                tools.set(i, new ToolPedidaResponse(tool.nome(), tool.entradaJson(), status, erro));
                iteracoes.set(iteracoes.size() - 1, new IteracaoTurnoResponse(
                        atual.numero(), atual.finishReason(), atual.tokensEntrada(), atual.tokensSaida(),
                        atual.tokensCacheLido(), atual.tokensCacheGravado(), List.copyOf(tools), atual.observacao()));
                return;
            }
        }
    }

    /** Verdadeiro se o pedido foi finalizado neste turno. */
    public boolean pedidoFinalizado() {
        return iteracoes.stream()
                .flatMap(i -> i.toolsPedidas().stream())
                .anyMatch(t -> t.nome().equals(FINALIZAR_PEDIDO) && t.status() == StatusTool.OK);
    }

    public int iteracoesIniciadas() {
        return iteracoes.size();
    }

    public List<IteracaoTurnoResponse> iteracoes() {
        return List.copyOf(iteracoes);
    }

    public static RegistroTurno de(Map<String, ?> contexto) {
        return (RegistroTurno) contexto.get(CHAVE);
    }

    private IteracaoTurnoResponse ultima() {
        if (iteracoes.isEmpty()) {
            throw new IllegalStateException("nenhuma iteração iniciada");
        }
        return iteracoes.get(iteracoes.size() - 1);
    }
}
