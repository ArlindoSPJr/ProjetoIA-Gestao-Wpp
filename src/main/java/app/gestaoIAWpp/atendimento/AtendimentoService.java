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
 * agente só enquanto a conversa está com o bot. Com a conversa aguardando um atendente, responde a mensagem fixa
 * sem chamar o agente; com um atendente já atendendo (HUMANO), só grava a mensagem do cliente e o bot fica calado
 * (RN09). Fica entre o canal (simulador/WhatsApp) e a IA.
 */
@Service
public class AtendimentoService {

    /**
     * Resposta fixa (RN10) enquanto a conversa aguarda um atendente (AGUARDANDO_HUMANO): o agente não é chamado.
     * Não vale para HUMANO, em que o bot não responde nada.
     */
    public static final String MENSAGEM_AGUARDANDO_ATENDENTE =
            "Seu atendimento está aguardando um atendente, que já foi avisado e vai responder por aqui.";

    /** Retorno sem texto (RN09): conversa em HUMANO, o atendente é quem responde; nada é gravado como do bot. */
    private static final AgenteResponse BOT_CALADO = new AgenteResponse(null, List.of(), false);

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
        if (estado == EstadoConversa.HUMANO) {
            return BOT_CALADO;
        }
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
