package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * O painel de atendimento: quadro e detalhe das conversas, assumir uma conversa que aguarda atendente, chamados
 * abertos e o stream de eventos. A empresa vem de
 * {@link EmpresaAtual}, nunca do cliente HTTP; conversa de outra empresa responde igual à inexistente (RN12, RN13).
 * Os records do módulo saem direto como corpo: não há DTO duplicado.
 *
 * <p>O {@link Clock} é opcional ({@link ObjectProvider}): a aplicação não registra um relógio global e o módulo não é
 * dono dele. Em produção vale o relógio do sistema; o teste injeta um relógio fixo só para tornar determinística a
 * janela de 24 horas do quadro (RN01, T02).
 */
@RestController
@RequestMapping("/api")
class ConversaController {

    /** RN01: a coluna BOT só mostra quem escreveu nas últimas 24 horas. */
    private static final long JANELA_DO_BOT_EM_HORAS = 24;

    private final ConversaService conversas;
    private final CanalAtendimento canal;
    private final EmpresaAtual empresaAtual;
    private final Clock clock;

    ConversaController(ConversaService conversas, CanalAtendimento canal, EmpresaAtual empresaAtual,
            ObjectProvider<Clock> relogio) {
        this.conversas = conversas;
        this.canal = canal;
        this.empresaAtual = empresaAtual;
        this.clock = relogio.getIfAvailable(Clock::systemDefaultZone);
    }

    @GetMapping("/conversas")
    Quadro quadro() {
        return conversas.quadro(empresaAtual.id(), OffsetDateTime.now(clock).minusHours(JANELA_DO_BOT_EM_HORAS));
    }

    @GetMapping("/conversas/{conversaId}")
    ResponseEntity<?> detalhe(@PathVariable UUID conversaId) {
        return conversas.detalhe(empresaAtual.id(), conversaId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("erro", "Conversa não encontrada.")));
    }

    /** Assume a conversa: 204, ou 404 (inexistente ou de outra empresa) e 409 (não aguarda atendente) pelos handlers. */
    @PostMapping("/conversas/{conversaId}/assumir")
    ResponseEntity<Void> assumir(@PathVariable UUID conversaId) {
        conversas.assumir(empresaAtual.id(), conversaId);
        return ResponseEntity.noContent().build();
    }

    /** O caminho literal vence o {@code /conversas/{conversaId}}: "eventos" nunca chega a ser lido como id. */
    @GetMapping(path = "/conversas/eventos", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter eventos() {
        return canal.inscrever(empresaAtual.id());
    }

    @GetMapping("/chamados")
    List<ChamadoResumo> chamados() {
        return conversas.chamadosAbertos(empresaAtual.id());
    }

    /** A mensagem é fixa na exceção: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(ConversaNaoEncontradaException.class)
    ResponseEntity<Map<String, String>> conversaNaoEncontrada(ConversaNaoEncontradaException e) {
        return ResponseEntity.status(404).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler(ConversaNaoAguardaAtendenteException.class)
    ResponseEntity<Map<String, String>> conversaNaoAguardaAtendente(ConversaNaoAguardaAtendenteException e) {
        return ResponseEntity.status(409).body(Map.of("erro", e.getMessage()));
    }

    /** Mensagem fixa: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> idMalformado() {
        return ResponseEntity.badRequest().body(Map.of("erro", "Id inválido."));
    }
}
