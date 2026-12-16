package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.pedido.PedidoFinalizado;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
     * O atendente assume a conversa (RN07): o UPDATE condicional leva AGUARDANDO_HUMANO a HUMANO (de dois atendentes
     * simultâneos só um vence; o outro recebe {@link ConversaNaoAguardaAtendenteException}), o chamado aberto passa a
     * ATENDIDO e CONVERSA_ASSUMIDA é publicado, tudo na mesma transação. O {@code chamadoId} do evento é nulo se não
     * havia chamado aberto.
     */
    @Transactional
    public void assumir(UUID empresaId, UUID conversaId) {
        Conversa conversa = conversas.findByEmpresaIdAndId(empresaId, conversaId)
                .orElseThrow(ConversaNaoEncontradaException::new);
        UUID clienteId = conversa.getClienteId();
        if (conversas.assumir(empresaId, conversaId) == 0) {
            throw new ConversaNaoAguardaAtendenteException();
        }
        UUID chamadoId = chamados.findByConversaIdAndEmpresaIdAndStatus(conversaId, empresaId, StatusChamado.ABERTO)
                .map(aberto -> {
                    aberto.atender();
                    return aberto.getId();
                }).orElse(null);
        eventos.publishEvent(new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, empresaId, clienteId,
                chamadoId));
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
        return new Quadro(
                coluna(porEstado, EstadoConversa.AGUARDANDO_HUMANO, porChamadoMaisAntigo(dados.chamadosPorConversa()),
                        dados),
                coluna(porEstado, EstadoConversa.HUMANO, porMensagemMaisRecente(dados.ultimas()), dados),
                coluna(porEstado, EstadoConversa.BOT, porMensagemMaisRecente(dados.ultimas()), dados));
    }

    /**
     * O detalhe da conversa (RN06): vazio se ela não existe ou é de outra empresa. Os dados do chamado são os do chamado
     * mais recente (RN05); sem chamado, motivos vazios e data e pedido nulos.
     */
    @Transactional(readOnly = true)
    public Optional<ConversaDetalhe> detalhe(UUID empresaId, UUID conversaId) {
        return conversas.findByEmpresaIdAndId(empresaId, conversaId).map(c -> detalheDe(empresaId, c));
    }

    private ConversaDetalhe detalheDe(UUID empresaId, Conversa conversa) {
        List<Conversa> daConversa = List.of(conversa);
        ClienteResumo cliente = resumoDoCliente(resumosDosClientes(empresaId, daConversa), conversa);
        Optional<Chamado> chamado = chamadosPorConversa(empresaId, daConversa)
                .getOrDefault(conversa.getId(), List.of()).stream().findFirst();
        UltimaMensagem doCliente = mensagens
                .findFirstByConversaIdAndAutorOrderByCriadoEmDesc(conversa.getId(), AutorMensagem.CLIENTE)
                .map(ConversaService::paraUltimaMensagem).orElse(null);
        return new ConversaDetalhe(conversa.getId(), conversa.getEstado(), conversa.getClienteId(),
                nomeExibido(cliente), cliente.telefone(),
                ultimasMensagens(empresaId, daConversa).get(conversa.getId()),
                chamado.map(Chamado::getPedidoId).orElse(null),
                chamado.map(c -> List.copyOf(c.getMotivos())).orElse(List.of()),
                chamado.map(Chamado::getCriadoEm).orElse(null), doCliente);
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
                nomeExibido(cliente), cliente.telefone(), dados.ultimas().get(conversa.getId()),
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

    /** RN03: nome, depois nome do perfil, depois telefone; texto em branco conta como ausente. */
    private static String nomeExibido(ClienteResumo cliente) {
        return Stream.of(cliente.nome(), cliente.nomePerfil()).filter(texto -> texto != null && !texto.isBlank())
                .findFirst().orElse(cliente.telefone());
    }

    /** RN05: o pedido é o do chamado mais recente (o primeiro da lista), aberto ou atendido; sem chamado, nulo. */
    private static UUID pedidoDoChamadoMaisRecente(List<Chamado> chamadosDaConversa) {
        return chamadosDaConversa.isEmpty() ? null : chamadosDaConversa.get(0).getPedidoId();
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

    /** RN02, aguardando humano: o chamado mais recente (o aberto) mais antigo primeiro; sem chamado, por último. */
    private static Comparator<Conversa> porChamadoMaisAntigo(Map<UUID, List<Chamado>> chamadosPorConversa) {
        return Comparator.comparing(conversa -> criadoEmDoChamadoMaisRecente(chamadosPorConversa, conversa),
                Comparator.nullsLast(Comparator.<OffsetDateTime>naturalOrder()));
    }

    private static OffsetDateTime criadoEmDoChamadoMaisRecente(Map<UUID, List<Chamado>> chamadosPorConversa,
            Conversa conversa) {
        List<Chamado> daConversa = chamadosPorConversa.getOrDefault(conversa.getId(), List.of());
        return daConversa.isEmpty() ? null : daConversa.get(0).getCriadoEm();
    }

    /** RN02, humano e bot: a última mensagem (qualquer autor) mais recente primeiro; sem mensagem, por último. */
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
