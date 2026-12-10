package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RegistroTurnoTest {

    @Test
    void iteracoesNaOrdemComDadosDaResposta() {
        RegistroTurno registro = new RegistroTurno();
        List<ToolPedidaResponse> tools = List.of(new ToolPedidaResponse("ver_carrinho", "{}"));

        assertThat(registro.iniciarIteracao()).isEqualTo(1);
        registro.concluirIteracao("tool_use", 10, 5, 0, 0, tools);
        assertThat(registro.iniciarIteracao()).isEqualTo(2);
        registro.concluirIteracao("end_turn", 20, 8, 4, 2, List.of());

        assertThat(registro.iteracoesIniciadas()).isEqualTo(2);
        assertThat(registro.iteracoes()).containsExactly(
                new IteracaoTurnoResponse(1, "tool_use", 10, 5, 0, 0, tools, null),
                new IteracaoTurnoResponse(2, "end_turn", 20, 8, 4, 2, List.of(), null));
    }

    @Test
    void deveIniciarComCacheZerado_quandoIteracaoAindaNaoConcluiu() {
        RegistroTurno registro = new RegistroTurno();

        registro.iniciarIteracao();

        IteracaoTurnoResponse it = registro.iteracoes().get(0);
        assertThat(it.tokensCacheLido()).isZero();
        assertThat(it.tokensCacheGravado()).isZero();
    }

    @Test
    void deveManterTokensDeCache_quandoObservarOuRegistrarExecucaoDepoisDeConcluir() {
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("end_turn", 20, 8, 4, 2, List.of(new ToolPedidaResponse("ver_carrinho", "{}")));

        registro.observar("nota");
        registro.registrarExecucao("ver_carrinho", StatusTool.OK, null);

        IteracaoTurnoResponse it = registro.iteracoes().get(0);
        assertThat(it.tokensCacheLido()).isEqualTo(4);
        assertThat(it.tokensCacheGravado()).isEqualTo(2);
        assertThat(it.observacao()).isEqualTo("nota");
        assertThat(it.toolsPedidas().get(0).status()).isEqualTo(StatusTool.OK);
    }

    @Test
    void observacaoVaiParaAUltimaIteracao() {
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 1, 1, 0, 0, List.of());
        registro.iniciarIteracao();
        registro.concluirIteracao("end_turn", 2, 2, 0, 0, List.of());
        registro.observar("limite atingido");

        List<IteracaoTurnoResponse> iteracoes = registro.iteracoes();
        assertThat(iteracoes.get(0).observacao()).isNull();
        assertThat(iteracoes.get(1).observacao()).isEqualTo("limite atingido");
        assertThat(iteracoes.get(1).finishReason()).isEqualTo("end_turn");
    }

    @Test
    void iteracaoIniciadaSemConclusaoApareceComNumero() {
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.observar("falha");

        assertThat(registro.iteracoes()).hasSize(1);
        IteracaoTurnoResponse it = registro.iteracoes().get(0);
        assertThat(it.numero()).isEqualTo(1);
        assertThat(it.finishReason()).isNull();
        assertThat(it.observacao()).isEqualTo("falha");
        assertThat(it.toolsPedidas()).isEmpty();
    }

    @Test
    void observarSemIteracaoNaoLancaENaoRegistra() {
        RegistroTurno registro = new RegistroTurno();

        registro.observar("falha");

        assertThat(registro.iteracoes()).isEmpty();
    }

    @Test
    void deveAtualizarAPrimeiraNaoExecutada_quandoDuasToolsTemOMesmoNome() {
        RegistroTurno registro = registroComTools(
                new ToolPedidaResponse("ver_carrinho", "{\"a\":1}"),
                new ToolPedidaResponse("ver_carrinho", "{\"a\":2}"));

        registro.registrarExecucao("ver_carrinho", StatusTool.OK, null);
        assertThat(registro.iteracoes().get(0).toolsPedidas()).containsExactly(
                new ToolPedidaResponse("ver_carrinho", "{\"a\":1}", StatusTool.OK, null),
                new ToolPedidaResponse("ver_carrinho", "{\"a\":2}"));

        registro.registrarExecucao("ver_carrinho", StatusTool.ERRO_NEGOCIO, "motivo");
        assertThat(registro.iteracoes().get(0).toolsPedidas()).containsExactly(
                new ToolPedidaResponse("ver_carrinho", "{\"a\":1}", StatusTool.OK, null),
                new ToolPedidaResponse("ver_carrinho", "{\"a\":2}", StatusTool.ERRO_NEGOCIO, "motivo"));
    }

    @Test
    void deveIgnorar_quandoNaoHaToolNaoExecutadaComONome() {
        RegistroTurno registro = registroComTools(new ToolPedidaResponse("ver_carrinho", "{}"));
        registro.registrarExecucao("ver_carrinho", StatusTool.OK, null);
        List<IteracaoTurnoResponse> antes = registro.iteracoes();

        registro.registrarExecucao("ver_carrinho", StatusTool.FALHA_TECNICA, "RuntimeException");
        registro.registrarExecucao("consultar_produto", StatusTool.OK, null);

        assertThat(registro.iteracoes()).isEqualTo(antes);
    }

    @Test
    void deveIgnorar_quandoNaoHaIteracao() {
        RegistroTurno registro = new RegistroTurno();

        registro.registrarExecucao("ver_carrinho", StatusTool.OK, null);

        assertThat(registro.iteracoes()).isEmpty();
    }

    @Test
    void deveGuardarStatusEErro() {
        RegistroTurno registro = registroComTools(new ToolPedidaResponse("ver_carrinho", "{}"));

        registro.registrarExecucao("ver_carrinho", StatusTool.FALHA_TECNICA, "RuntimeException");

        ToolPedidaResponse tool = registro.iteracoes().get(0).toolsPedidas().get(0);
        assertThat(tool.status()).isEqualTo(StatusTool.FALHA_TECNICA);
        assertThat(tool.erro()).isEqualTo("RuntimeException");
    }

    @Test
    void deveAtualizarSoAUltimaIteracao_quandoHaVarias() {
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 1, 1, 0, 0, List.of(new ToolPedidaResponse("ver_carrinho", "{}")));
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 1, 1, 0, 0, List.of(new ToolPedidaResponse("ver_carrinho", "{}")));

        registro.registrarExecucao("ver_carrinho", StatusTool.OK, null);

        assertThat(registro.iteracoes().get(0).toolsPedidas().get(0).status()).isEqualTo(StatusTool.NAO_EXECUTADA);
        assertThat(registro.iteracoes().get(1).toolsPedidas().get(0).status()).isEqualTo(StatusTool.OK);
    }

    private static RegistroTurno registroComTools(ToolPedidaResponse... tools) {
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 1, 1, 0, 0, List.of(tools));
        return registro;
    }

    @Test
    void deDevolveRegistroOuNull() {
        RegistroTurno registro = new RegistroTurno();

        assertThat(RegistroTurno.de(Map.of(RegistroTurno.CHAVE, registro))).isSameAs(registro);
        assertThat(RegistroTurno.de(Map.of())).isNull();
    }
}
