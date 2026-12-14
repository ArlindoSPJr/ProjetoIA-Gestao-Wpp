package app.gestaoIAWpp.simulador;

import app.gestaoIAWpp.conversa.EventoAtendimento;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Entrega os {@link EventoAtendimento} aos navegadores inscritos (SSE), separados por empresa. A entrega é
 * best effort (RN11): falha de envio só remove o inscrito, nunca afeta quem publicou o evento.
 */
@Component
public class CanalAtendimento {

    static final long TIMEOUT_MS = 1_800_000L;

    private static final Logger log = LoggerFactory.getLogger(CanalAtendimento.class);

    private final Map<UUID, Set<SseEmitter>> inscritosPorEmpresa = new ConcurrentHashMap<>();
    private final Supplier<SseEmitter> fabricaDeEmitter;

    public CanalAtendimento() {
        this(() -> new SseEmitter(TIMEOUT_MS));
    }

    CanalAtendimento(Supplier<SseEmitter> fabricaDeEmitter) {
        this.fabricaDeEmitter = fabricaDeEmitter;
    }

    public SseEmitter inscrever(UUID empresaId) {
        var emitter = fabricaDeEmitter.get();
        inscritosPorEmpresa.computeIfAbsent(empresaId, id -> new CopyOnWriteArraySet<>()).add(emitter);
        emitter.onCompletion(() -> remover(empresaId, emitter));
        emitter.onTimeout(() -> remover(empresaId, emitter));
        emitter.onError(erro -> remover(empresaId, emitter));
        abrirConexao(empresaId, emitter);
        return emitter;
    }

    /**
     * Comentário SSE (ignorado pelo EventSource) que força o envio dos cabeçalhos já na inscrição: o navegador sabe que a
     * conexão abriu antes do primeiro evento, e quem assina sabe que a inscrição existe.
     */
    private void abrirConexao(UUID empresaId, SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("conectado"));
        } catch (IOException e) {
            log.debug("Inscrito do atendimento removido ao abrir a conexão: {}", e.toString());
            remover(empresaId, emitter);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void aoEventoAtendimento(EventoAtendimento evento) {
        var inscritos = inscritosPorEmpresa.get(evento.empresaId());
        if (inscritos == null) {
            return;
        }
        for (var emitter : inscritos) {
            enviar(evento, emitter);
        }
    }

    /**
     * Fecha as conexões abertas quando o contexto começa a fechar (antes de o servidor web parar): sem isso o
     * desligamento gracioso espera até o prazo por requisições SSE que nunca terminam.
     */
    @EventListener(ContextClosedEvent.class)
    public void encerrar() {
        inscritosPorEmpresa.values().forEach(inscritos -> inscritos.forEach(SseEmitter::complete));
    }

    private void enviar(EventoAtendimento evento, SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name(evento.tipo().name()).data(evento, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            log.debug("Inscrito do atendimento removido após falha de envio: {}", e.toString());
            remover(evento.empresaId(), emitter);
        }
    }

    private void remover(UUID empresaId, SseEmitter emitter) {
        inscritosPorEmpresa.computeIfPresent(empresaId, (id, inscritos) -> {
            inscritos.remove(emitter);
            return inscritos;
        });
    }
}
