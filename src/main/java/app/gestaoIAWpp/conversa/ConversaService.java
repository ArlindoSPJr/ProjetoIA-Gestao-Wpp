package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.pedido.PedidoCancelado;
import app.gestaoIAWpp.pedido.PedidoConcluido;
import app.gestaoIAWpp.pedido.PedidoFinalizado;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private final ClienteService clientes;

    ConversaService(ConversaRepository conversas, MensagemConversaRepository mensagens, ChamadoRepository chamados,
            ApplicationEventPublisher eventos, ClienteService clientes) {
        this.conversas = conversas;
        this.mensagens = mensagens;
        this.chamados = chamados;
        this.eventos = eventos;
        this.clientes = clientes;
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
        // RN08: com o atendente já na conversa (HUMANO), chamar de novo não muda estado, chamado nem evento.
        if (conversa.getEstado() == EstadoConversa.HUMANO) {
            return;
        }
        conversa.aguardarHumano();
        chamados.findByConversaIdAndEmpresaIdAndStatus(conversa.getId(), empresaId, StatusChamado.ABERTO)
                .ifPresentOrElse(aberto -> atualizarChamado(aberto, motivo, pedidoId, empresaId, clienteId),
                        () -> abrirChamado(conversa, motivo, pedidoId));
    }

    /**
     * O atendente assume a conversa (RN07), em 2 comandos no caminho feliz: o UPDATE condicional leva AGUARDANDO_HUMANO
     * a HUMANO e devolve o cliente (de dois atendentes simultâneos só um vence), o UPDATE do chamado leva o aberto a
     * ATENDIDO, e CONVERSA_ASSUMIDA é publicado, tudo na mesma transação. O {@code chamadoId} do evento é nulo se não
     * havia chamado aberto. Sem linha no primeiro UPDATE, uma consulta separa
     * {@link ConversaNaoEncontradaException} (não existe na empresa) de {@link ConversaNaoAguardaAtendenteException}.
     */
    @Transactional
    public void assumir(UUID empresaId, UUID conversaId) {
        UUID clienteId = conversas.assumir(empresaId, conversaId)
                .orElseThrow(() -> recusaDoAssumir(empresaId, conversaId));
        UUID chamadoId = chamados.atenderAberto(empresaId, conversaId).orElse(null);
        eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, empresaId, clienteId,
                chamadoId));
    }

    private RuntimeException recusaDoAssumir(UUID empresaId, UUID conversaId) {
        return conversas.existsByEmpresaIdAndId(empresaId, conversaId)
                ? new ConversaNaoAguardaAtendenteException()
                : new ConversaNaoEncontradaException();
    }

    /** Síncrono, na transação de quem publica: se falhar, o pedido também é desfeito (ADR 0005). */
    @EventListener
    @Transactional
    public void aoFinalizarPedido(PedidoFinalizado evento) {
        chamarAtendente(evento.empresaId(), evento.clienteId(), MotivoChamado.PEDIDO_FINALIZADO, evento.pedidoId());
    }

    /** Síncrono, na transação do cancelamento (ADR 0005): se falhar, o cancelamento inteiro é desfeito. */
    @EventListener
    @Transactional
    public void aoCancelarPedido(PedidoCancelado evento) {
        encerrarAtendimento(evento.empresaId(), evento.clienteId());
    }

    /** Síncrono, na transação da conclusão (ADR 0005): se falhar, a conclusão inteira é desfeita. */
    @EventListener
    @Transactional
    public void aoConcluirPedido(PedidoConcluido evento) {
        encerrarAtendimento(evento.empresaId(), evento.clienteId());
    }

    /**
     * RN11: a conversa em HUMANO ou AGUARDANDO_HUMANO volta a BOT (em BOT fica como está) e os chamados ABERTO ou
     * ATENDIDO viram ENCERRADO. Se algo mudou, publica CHAMADO_ENCERRADO com o id do último chamado encerrado (nulo se
     * nenhum); se nada mudou, nenhum evento. A conversa é lida com trava, como nas outras escritas dela.
     */
    private void encerrarAtendimento(UUID empresaId, UUID clienteId) {
        UUID conversaId = conversaDoCliente(empresaId, clienteId).getId();
        boolean voltouAoBot = conversas.devolverAoBot(empresaId, conversaId).isPresent();
        List<UUID> encerrados = chamados.encerrarDaConversa(empresaId, conversaId);
        if (voltouAoBot || !encerrados.isEmpty()) {
            UUID ultimo = encerrados.isEmpty() ? null : encerrados.get(encerrados.size() - 1);
            eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, empresaId, clienteId,
                    ultimo));
        }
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

    /**
     * O quadro de conversas da empresa (RN01–RN05): aguardando humano e humano sempre; bot só se o cliente escreveu
     * desde {@code desde}. Cada coluna sai na ordem de exibição.
     */
    @Transactional(readOnly = true)
    public Quadro quadro(UUID empresaId, OffsetDateTime desde) {
        List<Conversa> doQuadro = conversas.doQuadro(empresaId, desde);
        if (doQuadro.isEmpty()) {
            return new Quadro(List.of(), List.of(), List.of());
        }
        DadosDasConversas dados = new DadosDasConversas(chamadosPorConversa(empresaId, doQuadro),
                ultimasMensagens(empresaId, doQuadro), resumosDosClientes(empresaId, doQuadro));
        Map<EstadoConversa, List<Conversa>> porEstado = doQuadro.stream()
                .collect(Collectors.groupingBy(Conversa::getEstado));
        Comparator<Conversa> ordem = porMensagemMaisRecente(dados.ultimas());
        return new Quadro(coluna(porEstado, EstadoConversa.AGUARDANDO_HUMANO, ordem, dados),
                coluna(porEstado, EstadoConversa.HUMANO, ordem, dados),
                coluna(porEstado, EstadoConversa.BOT, ordem, dados));
    }

    /**
     * O detalhe da conversa (RN02): vazio se ela não existe ou é de outra empresa. Em 2 consultas: a conversa e o
     * chamado mais recente (aberto ou atendido), de onde vêm pedido, motivos e data; sem chamado, motivos vazios e
     * pedido e data nulos.
     */
    @Transactional(readOnly = true)
    public Optional<ConversaDetalhe> detalhe(UUID empresaId, UUID conversaId) {
        return conversas.findByEmpresaIdAndId(empresaId, conversaId).map(c -> detalheDe(empresaId, c));
    }

    private ConversaDetalhe detalheDe(UUID empresaId, Conversa conversa) {
        Optional<Chamado> chamado = chamados.maisRecenteDaConversa(empresaId, conversa.getId());
        return new ConversaDetalhe(conversa.getId(), conversa.getEstado(),
                chamado.map(Chamado::getPedidoId).orElse(null),
                chamado.map(c -> List.copyOf(c.getMotivos())).orElse(List.of()),
                chamado.map(Chamado::getCriadoEm).orElse(null));
    }

    /** Reset da demo (RN12): roda antes do reset do pedido, porque o chamado referencia o pedido. */
    @Transactional
    public void reiniciarDemo(UUID empresaId) {
        conversas.apagarDaEmpresa(empresaId);
    }

    /** Os dados em lote que os cartões precisam, indexados pelo id da conversa (ou do cliente, nos resumos). */
    private record DadosDasConversas(Map<UUID, List<Chamado>> chamadosPorConversa,
            Map<UUID, UltimaMensagem> ultimas, Map<UUID, ClienteResumo> resumos) {
    }

    private static List<ConversaNoQuadro> coluna(Map<EstadoConversa, List<Conversa>> porEstado, EstadoConversa estado,
            Comparator<Conversa> ordem, DadosDasConversas dados) {
        return porEstado.getOrDefault(estado, List.of()).stream().sorted(ordem).map(c -> cartao(c, dados)).toList();
    }

    private static ConversaNoQuadro cartao(Conversa conversa, DadosDasConversas dados) {
        ClienteResumo cliente = resumoDoCliente(dados.resumos(), conversa);
        List<Chamado> doChamados = dados.chamadosPorConversa().getOrDefault(conversa.getId(), List.of());
        return new ConversaNoQuadro(conversa.getId(), conversa.getEstado(), conversa.getClienteId(),
                cliente.nomeExibido(), cliente.telefone(), dados.ultimas().get(conversa.getId()),
                pedidoDoChamadoMaisRecente(doChamados));
    }

    private Map<UUID, ClienteResumo> resumosDosClientes(UUID empresaId, List<Conversa> doQuadro) {
        return clientes.resumos(empresaId, doQuadro.stream().map(Conversa::getClienteId).distinct().toList());
    }

    /** O cliente da conversa sempre existe (chave estrangeira); se não voltou, é inconsistência, não caso de uso. */
    private static ClienteResumo resumoDoCliente(Map<UUID, ClienteResumo> resumos, Conversa conversa) {
        ClienteResumo cliente = resumos.get(conversa.getClienteId());
        if (cliente == null) {
            throw new IllegalStateException("Cliente da conversa não encontrado: " + conversa.getClienteId());
        }
        return cliente;
    }

    /**
     * RN05, RN13: o pedido é o do chamado mais recente (o primeiro da lista) que não está encerrado, aberto ou
     * atendido; sem chamado, ou só com chamado encerrado, nulo.
     */
    private static UUID pedidoDoChamadoMaisRecente(List<Chamado> chamadosDaConversa) {
        return chamadosDaConversa.stream()
                .filter(c -> c.getStatus() != StatusChamado.ENCERRADO)
                .findFirst()
                .map(Chamado::getPedidoId)
                .orElse(null);
    }

    /** Os chamados de cada conversa, do mais recente para o mais antigo. */
    private Map<UUID, List<Chamado>> chamadosPorConversa(UUID empresaId, List<Conversa> doQuadro) {
        return chamados.findByEmpresaIdAndConversaIdInOrderByCriadoEmDesc(empresaId, idsDe(doQuadro)).stream()
                .collect(Collectors.groupingBy(Chamado::getConversaId));
    }

    /** A última mensagem de cada conversa; em empate na data fica uma só. */
    private Map<UUID, UltimaMensagem> ultimasMensagens(UUID empresaId, List<Conversa> doQuadro) {
        return mensagens.ultimasDasConversas(empresaId, idsDe(doQuadro)).stream().collect(Collectors.toMap(
                MensagemConversa::getConversaId, ConversaService::paraUltimaMensagem, (primeira, outra) -> primeira));
    }

    private static UltimaMensagem paraUltimaMensagem(MensagemConversa mensagem) {
        return new UltimaMensagem(mensagem.getTexto(), mensagem.getAutor(), mensagem.getCriadoEm());
    }

    private static List<UUID> idsDe(List<Conversa> doQuadro) {
        return doQuadro.stream().map(Conversa::getId).toList();
    }

    /** RN01, as três colunas: a última mensagem (qualquer autor) mais recente primeiro; sem mensagem, por último. */
    private static Comparator<Conversa> porMensagemMaisRecente(Map<UUID, UltimaMensagem> ultimas) {
        return Comparator.comparing(conversa -> criadoEmDaUltimaMensagem(ultimas, conversa),
                Comparator.nullsLast(Comparator.<OffsetDateTime>reverseOrder()));
    }

    private static OffsetDateTime criadoEmDaUltimaMensagem(Map<UUID, UltimaMensagem> ultimas, Conversa conversa) {
        UltimaMensagem ultima = ultimas.get(conversa.getId());
        return ultima == null ? null : ultima.criadoEm();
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
