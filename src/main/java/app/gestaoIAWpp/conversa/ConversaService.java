package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.pedido.PedidoFinalizado;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversaService {

    private final ConversaRepository conversas;
    private final MensagemConversaRepository mensagens;
    private final ChamadoRepository chamados;
    private final ApplicationEventPublisher eventos;

    ConversaService(ConversaRepository conversas, MensagemConversaRepository mensagens, ChamadoRepository chamados,
            ApplicationEventPublisher eventos) {
        this.conversas = conversas;
        this.mensagens = mensagens;
        this.chamados = chamados;
        this.eventos = eventos;
    }

    /**
     * Grava a mensagem do cliente, devolve o estado e avisa a inbox (NOVA_MENSAGEM) em todo estado; o
     * {@code chamadoId} do evento é o do chamado aberto da conversa, ou nulo quando não há (ex.: em BOT).
     */
    @Transactional
    public EstadoConversa registrarMensagemDoCliente(UUID empresaId, UUID clienteId, String texto) {
        Conversa conversa = conversaDoCliente(empresaId, clienteId);
        mensagens.save(new MensagemConversa(conversa.getId(), AutorMensagem.CLIENTE, texto));
        conversa.registrarMensagemDoCliente(OffsetDateTime.now());
        UUID chamadoId = chamados
                .findByConversaIdAndEmpresaIdAndStatus(conversa.getId(), empresaId, StatusChamado.ABERTO)
                .map(Chamado::getId).orElse(null);
        eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.NOVA_MENSAGEM, empresaId, clienteId,
                chamadoId));
        return conversa.getEstado();
    }

    @Transactional
    public void registrarRespostaDoBot(UUID empresaId, UUID clienteId, String texto) {
        Conversa conversa = conversaDoCliente(empresaId, clienteId);
        mensagens.save(new MensagemConversa(conversa.getId(), AutorMensagem.BOT, texto));
    }

    /** Chama o atendente (RN07): reaproveita o chamado aberto da conversa ou abre um; {@code pedidoId} é opcional. */
    @Transactional
    public void chamarAtendente(UUID empresaId, UUID clienteId, MotivoChamado motivo, UUID pedidoId) {
        Conversa conversa = conversaDoCliente(empresaId, clienteId);
        conversa.aguardarHumano();
        chamados.findByConversaIdAndEmpresaIdAndStatus(conversa.getId(), empresaId, StatusChamado.ABERTO)
                .ifPresentOrElse(aberto -> atualizarChamado(aberto, motivo, pedidoId, empresaId, clienteId),
                        () -> abrirChamado(conversa, motivo, pedidoId));
    }

    /** Síncrono, na transação de quem publica: se falhar, o pedido também é desfeito (ADR 0005). */
    @EventListener
    @Transactional
    public void aoFinalizarPedido(PedidoFinalizado evento) {
        chamarAtendente(evento.empresaId(), evento.clienteId(), MotivoChamado.PEDIDO_FINALIZADO, evento.pedidoId());
    }

    @Transactional(readOnly = true)
    public List<ChamadoResumo> chamadosAbertos(UUID empresaId) {
        List<Chamado> abertos = chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(empresaId, StatusChamado.ABERTO);
        if (abertos.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = abertos.stream().map(Chamado::getConversaId).toList();
        Map<UUID, UUID> clientePorConversa = conversas.findByEmpresaIdAndIdIn(empresaId, ids).stream()
                .collect(Collectors.toMap(Conversa::getId, Conversa::getClienteId));
        return abertos.stream().map(c -> new ChamadoResumo(c.getId(), c.getConversaId(),
                clientePorConversa.get(c.getConversaId()), c.getPedidoId(), List.copyOf(c.getMotivos()),
                c.getCriadoEm())).toList();
    }

    /** Reset da demo (RN12): roda antes do reset do pedido, porque o chamado referencia o pedido. */
    @Transactional
    public void reiniciarDemo(UUID empresaId) {
        conversas.apagarDaEmpresa(empresaId);
    }

    private void abrirChamado(Conversa conversa, MotivoChamado motivo, UUID pedidoId) {
        Chamado novo = chamados.save(new Chamado(conversa.getId(), conversa.getEmpresaId(), pedidoId, motivo));
        eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ABERTO, conversa.getEmpresaId(),
                conversa.getClienteId(), novo.getId()));
    }

    private void atualizarChamado(Chamado aberto, MotivoChamado motivo, UUID pedidoId, UUID empresaId,
            UUID clienteId) {
        aberto.acrescentar(motivo, pedidoId);
        eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ATUALIZADO, empresaId, clienteId,
                aberto.getId()));
    }

    private Conversa conversaDoCliente(UUID empresaId, UUID clienteId) {
        conversas.inserirSeNaoExiste(empresaId, clienteId);
        return conversas.findByEmpresaIdAndClienteIdAndEstadoNot(empresaId, clienteId, EstadoConversa.ENCERRADA)
                .orElseThrow();
    }
}
