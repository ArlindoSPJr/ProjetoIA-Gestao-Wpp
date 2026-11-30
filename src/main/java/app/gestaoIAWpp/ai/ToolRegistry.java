package app.gestaoIAWpp.ai;

import java.util.List;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

/**
 * Junta as tools de todos os {@link AgentTool} na ordem recebida. A checagem de nomes duplicados e
 * o despacho pelo nome da tool são feitos pelo Spring AI.
 */
@Component
public class ToolRegistry {

    private final ToolCallback[] callbacks;

    public ToolRegistry(List<AgentTool> tools) {
        this.callbacks = ToolCallbacks.from(tools.toArray());
    }

    public ToolCallback[] callbacks() {
        return callbacks.clone();
    }
}
