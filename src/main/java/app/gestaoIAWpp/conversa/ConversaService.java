package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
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

    /** Grava a mensagem do cliente e devolve o estado; fora do BOT avisa a inbox (NOVA_MENSAGEM). */
    @Transactional
    public EstadoConversa registrarMensagemDoCliente(UUID empresaId, UUID clienteId, String texto) {
        Conversa conversa = conversaDoCliente(empresaId, clienteId);
        mensagens.save(new MensagemConversa(conversa.getId(), AutorMensagem.CLIENTE, texto));
        conversa.registrarMensagemDoCliente(OffsetDateTime.now());
        if (conversa.getEstado() != EstadoConversa.BOT) {
            UUID chamadoId = chamados
                    .findByConversaIdAndEmpresaIdAndStatus(conversa.getId(), empresaId, StatusChamado.ABERTO)
                    .map(Chamado::getId).orElse(null);
            eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.NOVA_MENSAGEM, empresaId, clienteId,
                    chamadoId));
        }
        return conversa.getEstado();
    }

    @Transactional
    public void registrarRespostaDoBot(UUID empresaId, UUID clienteId, String texto) {
        Conversa conversa = conversaDoCliente(empresaId, clienteId);
        mensagens.save(new MensagemConversa(conversa.getId(), AutorMensagem.BOT, texto));
    }

    private Conversa conversaDoCliente(UUID empresaId, UUID clienteId) {
        conversas.inserirSeNaoExiste(empresaId, clienteId);
        return conversas.findByEmpresaIdAndClienteIdAndEstadoNot(empresaId, clienteId, EstadoConversa.ENCERRADA)
                .orElseThrow();
    }
}
