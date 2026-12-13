package app.gestaoIAWpp.atendimento;

import app.gestaoIAWpp.ai.AgenteAtendimento;
import app.gestaoIAWpp.ai.AgenteResponse;
import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.conversa.EstadoConversa;
import app.gestaoIAWpp.conversa.MotivoChamado;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Entrada agnóstica de canal: valida a mensagem, resolve número, empresa e cliente, grava a conversa e repassa ao
 * agente só enquanto a conversa está com o bot. Fica entre o canal (simulador/WhatsApp) e a IA.
 */
@Service
public class AtendimentoService {

    /** Resposta fixa (RN10) enquanto a conversa não está com o bot: o bot fica calado e o agente não é chamado. */
    public static final String MENSAGEM_AGUARDANDO_ATENDENTE =
            "Seu atendimento está aguardando um atendente, que já foi avisado e vai responder por aqui.";

    private final NumeroWhatsappService numeros;
    private final ClienteService clientes;
    private final ConversaService conversas;
    private final AgenteAtendimento agente;

    public AtendimentoService(NumeroWhatsappService numeros, ClienteService clientes, ConversaService conversas,
            AgenteAtendimento agente) {
        this.numeros = numeros;
        this.clientes = clientes;
        this.conversas = conversas;
        this.agente = agente;
    }

    /** {@code telefone} pode ser nulo: o webhook do WhatsApp pode não informá-lo. */
    public AgenteResponse processarMensagem(String phoneNumberId, String userId, String telefone, String texto) {
        if (userId == null || userId.isBlank() || texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("Telefone e texto são obrigatórios.");
        }
        UUID empresaId = numeros.empresaDoNumero(phoneNumberId);
        ClienteResumo cliente = clientes.identificar(empresaId, userId, telefone);
        String textoSemEspacos = texto.strip();
        EstadoConversa estado = conversas.registrarMensagemDoCliente(empresaId, cliente.id(), textoSemEspacos);
        AgenteResponse resposta = estado == EstadoConversa.BOT
                ? responderComAgente(empresaId, cliente.id(), textoSemEspacos)
                : new AgenteResponse(MENSAGEM_AGUARDANDO_ATENDENTE, List.of(), false);
        conversas.registrarRespostaDoBot(empresaId, cliente.id(), resposta.texto());
        return resposta;
    }

    private AgenteResponse responderComAgente(UUID empresaId, UUID clienteId, String texto) {
        AgenteResponse resposta = agente.responder(empresaId, clienteId, texto);
        if (resposta.fallback()) {
            conversas.chamarAtendente(empresaId, clienteId, MotivoChamado.FALHA_TECNICA, null);
        }
        return resposta;
    }
}
