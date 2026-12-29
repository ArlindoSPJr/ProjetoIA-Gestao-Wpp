package app.gestaoIAWpp.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * A memória do agente de cada cliente na Session API: quando nasce, vence e é apagada, e como lê-la.
 *
 * <p>Cada memória é uma sessão com id novo e o {@code clienteId} como dono: o isolamento entre empresas vem
 * dele, que é único e vem sempre do sistema (ADR 0008). A memória é apagada inteira quando o pedido é
 * finalizado, depois do prazo de inatividade (na chegada da mensagem e na limpeza periódica) e no reset.
 */
@Component
class MemoriaAgente implements SchedulingConfigurer {

    /** Valor de {@link SessionAttributes#AGENT_NAME}, indexado, para o reset e a limpeza acharem todas. */
    private static final String AGENTE = "atendimento";

    private static final Logger log = LoggerFactory.getLogger(MemoriaAgente.class);

    private final SessionService sessoes;
    private final Duration inatividade;
    private final Duration intervaloLimpeza;
    private final Clock relogio;

    /** Um lock por cliente: turnos do mesmo cliente e a limpeza não podem intercalar na memória. */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    /** Memórias de turnos em andamento: o reset não as apaga, o próprio turno apaga ao terminar. */
    private final Set<String> emUso = ConcurrentHashMap.newKeySet();

    /** Por memória de turno em andamento, se a compra terminou nele. */
    private final Map<String, BooleanSupplier> compraDoTurno = new ConcurrentHashMap<>();

    /** Incrementada a cada reset: o turno que começou antes dele não deixa memória. */
    private final AtomicLong geracao = new AtomicLong();

    /**
     * O reset escreve e os turnos leem, só enquanto escolhem a memória: nenhum turno fica com uma que o reset
     * está apagando, porque a biblioteca a recriaria sem dono e nada mais a limparia.
     */
    private final ReadWriteLock travaDoReset = new ReentrantReadWriteLock();

    @Autowired
    MemoriaAgente(SessionService sessoes, AgenteProperties props, ObjectProvider<Clock> relogio) {
        this(sessoes, props, relogio.getIfAvailable(Clock::systemUTC));
    }

    MemoriaAgente(SessionService sessoes, AgenteProperties props, Clock relogio) {
        this.sessoes = sessoes;
        this.inatividade = props.memoria().inatividade();
        this.intervaloLimpeza = props.memoria().intervaloLimpeza();
        this.relogio = relogio;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar agendamentos) {
        agendamentos.addFixedDelayTask(new FixedDelayTask(this::apagarVencidas, intervaloLimpeza, intervaloLimpeza));
    }

    SessionService sessoes() {
        return sessoes;
    }

    /**
     * Roda o turno com a memória do cliente, sob o lock dele. Ao fim, mesmo com falha, apaga a memória se a
     * compra terminou ou se houve reset durante o turno.
     *
     * @param turno recebe o id da memória
     */
    <T> T noTurno(UUID clienteId, BooleanSupplier compraTerminou, Function<String, T> turno) {
        synchronized (lockDe(clienteId.toString())) {
            long geracaoDoTurno = geracao.get();
            String id = reservarMemoria(clienteId);
            compraDoTurno.put(id, compraTerminou);
            try {
                return turno.apply(id);
            } finally {
                emUso.remove(id);
                if (compraTerminou.getAsBoolean() || geracao.get() != geracaoDoTurno) {
                    apagarSemFalhar(clienteId, id);
                }
                compraDoTurno.remove(id);
            }
        }
    }

    /**
     * Se o turno em andamento nesta memória finalizou o pedido, ou seja, ela vai ser apagada ao fim dele e não
     * vale a pena compactá-la. A compactação roda em segundo plano e pode chegar antes da exclusão.
     */
    boolean compraTerminou(String idDaMemoria) {
        BooleanSupplier compra = compraDoTurno.get(idDaMemoria);
        return compra != null && compra.getAsBoolean();
    }

    MemoriaResponse ver(UUID clienteId) {
        List<SessionEvent> eventos = memoriasDe(clienteId).stream()
                .flatMap(memoria -> sessoes.getEvents(memoria.id(), EventFilter.active()).stream())
                .toList();
        int turnos = NotasNaMemoria.turnosLiterais(eventos);
        return NotasNaMemoria.ler(eventos)
                .map(guardadas -> new MemoriaResponse(guardadas.notas(), turnos, guardadas.tokens()))
                .orElseGet(() -> new MemoriaResponse(null, turnos, new MemoriaResponse.TokensExtracao(0, 0)));
    }

    void apagarTodas() {
        travaDoReset.writeLock().lock();
        try {
            geracao.incrementAndGet();
            for (Session memoria : todas()) {
                if (!emUso.contains(memoria.id())) {
                    sessoes.delete(memoria.id());
                }
            }
        } finally {
            travaDoReset.writeLock().unlock();
        }
    }

    void apagarVencidas() {
        for (Session memoria : todas()) {
            try {
                apagarSeVencida(memoria);
            } catch (RuntimeException e) {
                log.warn("Falha ao limpar a memória do cliente {}.", SessionAttributes.principalName(memoria), e);
            }
        }
    }

    private void apagarSeVencida(Session memoria) {
        if (!vencida(memoria)) {
            return;
        }
        synchronized (lockDe(SessionAttributes.principalName(memoria))) {
            // um turno pode ter rodado entre a listagem e o lock
            if (vencida(memoria)) {
                sessoes.delete(memoria.id());
            }
        }
    }

    /** Escolhe a memória do turno e a marca como em uso, sem um reset no meio. */
    private String reservarMemoria(UUID clienteId) {
        travaDoReset.readLock().lock();
        try {
            String id = idDaMemoria(clienteId);
            emUso.add(id);
            return id;
        } finally {
            travaDoReset.readLock().unlock();
        }
    }

    /** O id da memória atual do cliente; apaga a vencida e cria uma se não houver. */
    private String idDaMemoria(UUID clienteId) {
        for (Session memoria : memoriasDe(clienteId)) {
            if (!vencida(memoria)) {
                return memoria.id();
            }
            sessoes.delete(memoria.id());
        }
        return sessoes.create(CreateSessionRequest.builder()
                .id(UUID.randomUUID().toString())
                .metadata(SessionAttributes.PRINCIPAL_NAME, clienteId.toString())
                .metadata(SessionAttributes.AGENT_NAME, AGENTE)
                .build()).id();
    }

    private List<Session> memoriasDe(UUID clienteId) {
        return sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, clienteId.toString());
    }

    private List<Session> todas() {
        return sessoes.findByMetadata(SessionAttributes.AGENT_NAME, AGENTE);
    }

    /** Sem atividade há mais que o prazo. A atividade é o evento mais novo (D10), não a criação da sessão. */
    private boolean vencida(Session memoria) {
        List<SessionEvent> ultimos = sessoes.getEvents(memoria.id(), EventFilter.lastN(1));
        Instant ultima = ultimos.isEmpty() ? memoria.createdAt() : ultimos.get(ultimos.size() - 1).getTimestamp();
        return Duration.between(ultima, relogio.instant()).compareTo(inatividade) > 0;
    }

    private void apagarSemFalhar(UUID clienteId, String id) {
        try {
            sessoes.delete(id);
        } catch (RuntimeException e) {
            log.warn("Falha ao apagar a memória do cliente {}.", clienteId, e);
        }
    }

    private Object lockDe(String cliente) {
        return locks.computeIfAbsent(cliente, c -> new Object());
    }
}
