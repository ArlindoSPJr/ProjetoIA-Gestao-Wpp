package app.gestaoIAWpp.ai;

import app.gestaoIAWpp.comum.ErroDeNegocio;
import java.util.Arrays;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.metadata.ToolMetadata;
import tools.jackson.core.JacksonException;

/**
 * Decorator de uma tool que registra o desfecho no {@link RegistroTurno} e separa erro de negócio de
 * falha técnica.
 *
 * <ul>
 *   <li>Sucesso: {@code OK}, devolve o resultado.</li>
 *   <li>Exceção com o marcador {@link ErroDeNegocio}: {@code ERRO_NEGOCIO}, a mensagem dela volta ao modelo.</li>
 *   <li>Argumentos que não convertem do JSON (Jackson): {@code ERRO_NEGOCIO}, com uma mensagem fixa.</li>
 *   <li>Qualquer outra exceção: {@code FALHA_TECNICA} só com o nome da classe, e lança
 *       {@link FalhaTecnicaNaToolException}, que interrompe o turno.</li>
 * </ul>
 *
 * <p>O Spring AI embrulha o que o método da tool lança (e a falha de conversão) numa
 * {@link ToolExecutionException}; a classificação olha a causa dela.
 */
final class ToolCallbackMonitorado implements ToolCallback {

    private final ToolCallback alvo;

    private ToolCallbackMonitorado(ToolCallback alvo) {
        this.alvo = alvo;
    }

    static ToolCallback[] envolver(ToolCallback[] callbacks) {
        return Arrays.stream(callbacks).map(ToolCallbackMonitorado::new).toArray(ToolCallback[]::new);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return alvo.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return alvo.getToolMetadata();
    }

    @Override
    public String call(String entrada) {
        return call(entrada, new ToolContext(Map.of()));
    }

    @Override
    public String call(String entrada, ToolContext ctx) {
        RegistroTurno registro = ctx == null ? null : RegistroTurno.de(ctx.getContext());
        if (registro == null) {
            throw new IllegalStateException("RegistroTurno ausente do ToolContext (chave " + RegistroTurno.CHAVE + ")");
        }
        String nome = alvo.getToolDefinition().name();
        try {
            String resultado = alvo.call(entrada, ctx);
            registro.registrarExecucao(nome, StatusTool.OK, null);
            return resultado;
        } catch (RuntimeException e) {
            Throwable causa = e instanceof ToolExecutionException ? e.getCause() : e;
            String mensagem = mensagemDeNegocio(nome, causa);
            if (mensagem == null) {
                registro.registrarExecucao(nome, StatusTool.FALHA_TECNICA, causa.getClass().getSimpleName());
                throw new FalhaTecnicaNaToolException(nome, causa);
            }
            registro.registrarExecucao(nome, StatusTool.ERRO_NEGOCIO, mensagem);
            return mensagem;
        }
    }

    /** A mensagem a devolver ao modelo, ou {@code null} quando a causa é falha técnica. */
    private static String mensagemDeNegocio(String nome, Throwable causa) {
        if (causa instanceof ErroDeNegocio) {
            return causa.getMessage();
        }
        if (causa instanceof JacksonException) {
            return "Os argumentos de " + nome + " são inválidos. Confira o formato e tente de novo.";
        }
        return null;
    }
}
