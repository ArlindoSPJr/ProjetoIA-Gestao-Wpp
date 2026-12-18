package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.pedido.PedidoCancelado;
import app.gestaoIAWpp.pedido.PedidoConcluido;
import app.gestaoIAWpp.pedido.PedidoFinalizado;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ConversaServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final UUID CONVERSA = UUID.randomUUID();
    private static final UUID CHAMADO = UUID.randomUUID();
    private static final UUID PEDIDO = UUID.randomUUID();

    @Mock
    ConversaRepository conversas;

    @Mock
    MensagemConversaRepository mensagens;

    @Mock
    ChamadoRepository chamados;

    @Mock
    ApplicationEventPublisher eventos;

    @Mock
    ClienteService clientes;

    ConversaService service;

    @BeforeEach
    void montarServico() {
        service = new ConversaService(conversas, mensagens, chamados, eventos, clientes);
    }

    private static Conversa conversaComId() {
        Conversa conversa = new Conversa(EMPRESA, CLIENTE);
        ReflectionTestUtils.setField(conversa, "id", CONVERSA);
        return conversa;
    }

    private static Chamado chamadoComId(UUID pedidoId, MotivoChamado motivo) {
        Chamado chamado = new Chamado(CONVERSA, EMPRESA, pedidoId, motivo);
        ReflectionTestUtils.setField(chamado, "id", CHAMADO);
        return chamado;
    }

    private Conversa conversaExistente() {
        Conversa conversa = conversaComId();
        when(conversas.findByEmpresaIdAndClienteIdAndEstadoNot(EMPRESA, CLIENTE, EstadoConversa.ENCERRADA))
                .thenReturn(Optional.of(conversa));
        return conversa;
    }

    @Test
    @DisplayName("T21 conversa em BOT grava a mensagem e publica NOVA_MENSAGEM sem chamado")
    void devePublicarNovaMensagemSemChamado_quandoConversaEstaEmBot() {
        Conversa conversa = conversaExistente();
        OffsetDateTime antes = OffsetDateTime.now();

        EstadoConversa estado = service.registrarMensagemDoCliente(EMPRESA, CLIENTE, "oi");

        OffsetDateTime depois = OffsetDateTime.now();
        assertThat(estado).isEqualTo(EstadoConversa.BOT);
        ArgumentCaptor<MensagemConversa> mensagem = ArgumentCaptor.forClass(MensagemConversa.class);
        verify(mensagens).save(mensagem.capture());
        assertThat(mensagem.getValue()).extracting("conversaId", "autor", "texto")
                .containsExactly(CONVERSA, AutorMensagem.CLIENTE, "oi");
        assertThat(conversa.getUltimaMensagemClienteEm()).isBetween(antes, depois);
        verify(conversas).inserirSeNaoExiste(EMPRESA, CLIENTE);
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.NOVA_MENSAGEM, EMPRESA, CLIENTE, null));
    }

    @Test
    @DisplayName("T23 conversa aguardando humano grava a mensagem e publica NOVA_MENSAGEM com o chamado aberto")
    void deveRetornarAguardandoHumanoEPublicarNovaMensagem_quandoConversaAguardaHumano() {
        conversaExistente().aguardarHumano();
        chamadoAberto(null);

        EstadoConversa estado = service.registrarMensagemDoCliente(EMPRESA, CLIENTE, "e agora?");

        assertThat(estado).isEqualTo(EstadoConversa.AGUARDANDO_HUMANO);
        verify(mensagens).save(any(MensagemConversa.class));
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.NOVA_MENSAGEM, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T26 resposta do bot é gravada com autor BOT e não mexe na data nem publica evento")
    void deveGravarMensagemComAutorBot_quandoRegistrarRespostaDoBot() {
        Conversa conversa = conversaExistente();

        service.registrarRespostaDoBot(EMPRESA, CLIENTE, "claro!");

        ArgumentCaptor<MensagemConversa> mensagem = ArgumentCaptor.forClass(MensagemConversa.class);
        verify(mensagens).save(mensagem.capture());
        assertThat(mensagem.getValue()).extracting("conversaId", "autor", "texto")
                .containsExactly(CONVERSA, AutorMensagem.BOT, "claro!");
        assertThat(conversa.getUltimaMensagemClienteEm()).isNull();
        verify(eventos, never()).publishEvent(any(Object.class));
    }

    private Chamado chamadoAberto(UUID pedidoId) {
        Chamado chamado = chamadoComId(pedidoId, MotivoChamado.CLIENTE_PEDIU);
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.of(chamado));
        return chamado;
    }

    @Test
    @DisplayName("T20 sem chamado aberto cria o chamado, move a conversa para AGUARDANDO_HUMANO e publica CHAMADO_ABERTO")
    void deveCriarChamadoEPublicarChamadoAberto_quandoNaoHaChamadoAberto() {
        Conversa conversa = conversaExistente();
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.empty());
        when(chamados.save(any(Chamado.class))).thenAnswer(i -> {
            Chamado salvo = i.getArgument(0);
            ReflectionTestUtils.setField(salvo, "id", CHAMADO);
            return salvo;
        });

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.CLIENTE_PEDIU, PEDIDO);

        assertThat(conversa.getEstado()).isEqualTo(EstadoConversa.AGUARDANDO_HUMANO);
        ArgumentCaptor<Chamado> salvo = ArgumentCaptor.forClass(Chamado.class);
        verify(chamados).save(salvo.capture());
        assertThat(salvo.getValue().getMotivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU);
        assertThat(salvo.getValue().getPedidoId()).isEqualTo(PEDIDO);
        assertThat(salvo.getValue().getConversaId()).isEqualTo(CONVERSA);
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ABERTO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T20 conversa em HUMANO não muda de estado, não mexe em chamado e não publica evento")
    void deveNaoFazerNada_quandoChamarAtendenteComConversaEmHumano() {
        Conversa conversa = conversaExistente();
        ReflectionTestUtils.setField(conversa, "estado", EstadoConversa.HUMANO);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.CLIENTE_PEDIU, PEDIDO);

        assertThat(conversa.getEstado()).isEqualTo(EstadoConversa.HUMANO);
        verifyNoInteractions(chamados, eventos);
    }

    @Test
    @DisplayName("T21 com chamado aberto acrescenta o motivo ao mesmo chamado e publica CHAMADO_ATUALIZADO")
    void deveAcrescentarMotivoEPublicarChamadoAtualizado_quandoJaHaChamadoAberto() {
        conversaExistente();
        Chamado existente = chamadoAberto(null);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.FALHA_TECNICA, null);

        assertThat(existente.getMotivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU, MotivoChamado.FALHA_TECNICA);
        verify(chamados, never()).save(any(Chamado.class));
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ATUALIZADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("Chamado aberto sem pedido passa a guardar o pedido que chega com o novo motivo")
    void deveGuardarOPedido_quandoChamadoAbertoRecebePedidoId() {
        conversaExistente();
        Chamado existente = chamadoAberto(null);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.PEDIDO_FINALIZADO, PEDIDO);

        assertThat(existente.getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("Chamado aberto com pedido mantém o pedido quando o novo motivo vem sem pedido")
    void deveManterOPedido_quandoNovoMotivoVemSemPedidoId() {
        conversaExistente();
        Chamado existente = chamadoAberto(PEDIDO);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.FALHA_TECNICA, null);

        assertThat(existente.getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("T22 pedido finalizado chama o atendente com o motivo PEDIDO_FINALIZADO e o pedido do evento")
    void deveChamarAtendenteComPedidoFinalizado_quandoPedidoFinalizado() {
        conversaExistente();
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.empty());
        when(chamados.save(any(Chamado.class))).thenAnswer(i -> i.getArgument(0));

        service.aoFinalizarPedido(new PedidoFinalizado(PEDIDO, EMPRESA, CLIENTE));

        ArgumentCaptor<Chamado> salvo = ArgumentCaptor.forClass(Chamado.class);
        verify(chamados).save(salvo.capture());
        assertThat(salvo.getValue().getMotivos()).containsExactly(MotivoChamado.PEDIDO_FINALIZADO);
        assertThat(salvo.getValue().getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("Chamados abertos saem com o cliente da conversa, a data de criação e motivos imutáveis")
    void deveDevolverResumosComClienteDaConversa_quandoHaChamadosAbertos() {
        Chamado chamado = chamadoComId(PEDIDO, MotivoChamado.PEDIDO_FINALIZADO);
        // criado_em é preenchido pelo banco (insertable = false): aqui simula o valor lido da linha.
        OffsetDateTime criadoEm = OffsetDateTime.parse("2026-12-12T10:15:30-03:00");
        ReflectionTestUtils.setField(chamado, "criadoEm", criadoEm);
        when(chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(EMPRESA, StatusChamado.ABERTO))
                .thenReturn(List.of(chamado));
        when(conversas.findByEmpresaIdAndIdIn(EMPRESA, List.of(CONVERSA))).thenReturn(List.of(conversaComId()));

        List<ChamadoResumo> resumos = service.chamadosAbertos(EMPRESA);

        assertThat(resumos).containsExactly(new ChamadoResumo(CHAMADO, CONVERSA, CLIENTE, PEDIDO,
                List.of(MotivoChamado.PEDIDO_FINALIZADO), criadoEm));
        assertThatThrownBy(() -> resumos.get(0).motivos().add(MotivoChamado.FALHA_TECNICA))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("Sem chamados abertos devolve lista vazia sem consultar as conversas")
    void deveDevolverListaVazia_quandoNaoHaChamadosAbertos() {
        when(chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(EMPRESA, StatusChamado.ABERTO))
                .thenReturn(List.of());

        assertThat(service.chamadosAbertos(EMPRESA)).isEmpty();
        verifyNoInteractions(conversas);
    }

    @Test
    @DisplayName("Reiniciar a demo apaga as conversas da empresa")
    void deveApagarConversasDaEmpresa_quandoReiniciarDemo() {
        service.reiniciarDemo(EMPRESA);

        verify(conversas).apagarDaEmpresa(EMPRESA);
    }

    private static final OffsetDateTime DESDE = OffsetDateTime.parse("2026-12-15T00:00:00-03:00");

    private static Conversa conversa(EstadoConversa estado) {
        Conversa conversa = new Conversa(EMPRESA, UUID.randomUUID());
        ReflectionTestUtils.setField(conversa, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(conversa, "estado", estado);
        return conversa;
    }

    private static ClienteResumo resumo(Conversa conversa, String nome, String nomePerfil, String telefone) {
        return new ClienteResumo(conversa.getClienteId(), "BR." + telefone, telefone, nome, nomePerfil);
    }

    private static ClienteResumo resumo(Conversa conversa) {
        return resumo(conversa, "Cliente", null, "5511999990000");
    }

    private static List<ClienteResumo> resumos(Conversa... doQuadro) {
        return Stream.of(doQuadro).map(ConversaServiceTest::resumo).toList();
    }

    private static MensagemConversa mensagem(Conversa conversa, AutorMensagem autor, String texto, String criadoEm) {
        MensagemConversa mensagem = new MensagemConversa(conversa.getId(), autor, texto);
        // criado_em é preenchido pelo banco (insertable = false): aqui simula o valor lido da linha.
        ReflectionTestUtils.setField(mensagem, "criadoEm", OffsetDateTime.parse(criadoEm));
        return mensagem;
    }

    private static Chamado chamadoDa(Conversa conversa, UUID pedidoId, String criadoEm) {
        Chamado chamado = new Chamado(conversa.getId(), EMPRESA, pedidoId, MotivoChamado.CLIENTE_PEDIU);
        ReflectionTestUtils.setField(chamado, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(chamado, "criadoEm", OffsetDateTime.parse(criadoEm));
        return chamado;
    }

    private void stubQuadro(List<Conversa> doQuadro, List<MensagemConversa> ultimas, List<Chamado> doChamados,
            List<ClienteResumo> dosClientes) {
        when(conversas.doQuadro(EMPRESA, DESDE)).thenReturn(doQuadro);
        when(mensagens.ultimasDasConversas(eq(EMPRESA), anyCollection())).thenReturn(ultimas);
        when(chamados.findByEmpresaIdAndConversaIdInOrderByCriadoEmDesc(eq(EMPRESA), anyCollection()))
                .thenReturn(doChamados);
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(
                dosClientes.stream().collect(Collectors.toMap(ClienteResumo::id, Function.identity())));
    }

    private static List<UUID> ids(List<ConversaNoQuadro> cartoes) {
        return cartoes.stream().map(ConversaNoQuadro::conversaId).toList();
    }

    @Test
    @DisplayName("T01 cada conversa vai para a coluna do seu estado, com cliente e estado no cartão")
    void deveAgruparCadaConversaNaSuaColuna_quandoQuadroTemUmaPorEstado() {
        Conversa bot = conversa(EstadoConversa.BOT);
        Conversa aguardando = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        Conversa humano = conversa(EstadoConversa.HUMANO);
        stubQuadro(List.of(bot, aguardando, humano), List.of(), List.of(), resumos(bot, aguardando, humano));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(ids(quadro.bot())).containsExactly(bot.getId());
        assertThat(ids(quadro.aguardandoHumano())).containsExactly(aguardando.getId());
        assertThat(ids(quadro.humano())).containsExactly(humano.getId());
        assertThat(quadro.aguardandoHumano().get(0)).extracting(ConversaNoQuadro::estado, ConversaNoQuadro::clienteId)
                .containsExactly(EstadoConversa.AGUARDANDO_HUMANO, aguardando.getClienteId());
    }

    @Test
    @DisplayName("T01 aguardando humano sai pela mensagem mais recente, não pelo chamado mais antigo")
    void deveOrdenarAguardandoPelaMensagemMaisRecente_quandoChamadoNovoTemMensagemNova() {
        Conversa chamadoAntigoMensagemAntiga = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        Conversa chamadoNovoMensagemNova = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        List<MensagemConversa> ultimas = List.of(
                mensagem(chamadoAntigoMensagemAntiga, AutorMensagem.CLIENTE, "a", "2026-12-16T11:00:00-03:00"),
                mensagem(chamadoNovoMensagemNova, AutorMensagem.CLIENTE, "b", "2026-12-16T12:30:00-03:00"));
        List<Chamado> doChamados = List.of(chamadoDa(chamadoNovoMensagemNova, null, "2026-12-16T12:00:00-03:00"),
                chamadoDa(chamadoAntigoMensagemAntiga, null, "2026-12-16T10:00:00-03:00"));
        stubQuadro(List.of(chamadoAntigoMensagemAntiga, chamadoNovoMensagemNova), ultimas, doChamados,
                resumos(chamadoAntigoMensagemAntiga, chamadoNovoMensagemNova));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(ids(quadro.aguardandoHumano())).containsExactly(chamadoNovoMensagemNova.getId(),
                chamadoAntigoMensagemAntiga.getId());
    }

    @Test
    @DisplayName("T02 aguardando humano sem mensagem fica por último")
    void deveColocarAguardandoSemMensagemPorUltimo_quandoOutraTemMensagem() {
        Conversa semMensagem = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        Conversa comMensagem = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        List<MensagemConversa> ultimas = List.of(
                mensagem(comMensagem, AutorMensagem.CLIENTE, "oi", "2026-12-16T11:00:00-03:00"));
        stubQuadro(List.of(semMensagem, comMensagem), ultimas, List.of(), resumos(semMensagem, comMensagem));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(ids(quadro.aguardandoHumano())).containsExactly(comMensagem.getId(), semMensagem.getId());
    }

    @Test
    @DisplayName("T05 humano e bot saem pela mensagem mais recente (qualquer autor), sem mensagem por último")
    void deveOrdenarPelaMensagemMaisRecente_quandoConversasEmBotOuHumano() {
        Conversa humanoAntigo = conversa(EstadoConversa.HUMANO);
        Conversa humanoRecente = conversa(EstadoConversa.HUMANO);
        Conversa humanoSemMensagem = conversa(EstadoConversa.HUMANO);
        Conversa botAntigo = conversa(EstadoConversa.BOT);
        Conversa botRecente = conversa(EstadoConversa.BOT);
        Conversa botSemMensagem = conversa(EstadoConversa.BOT);
        List<MensagemConversa> ultimas = List.of(
                mensagem(humanoAntigo, AutorMensagem.ATENDENTE, "h1", "2026-12-16T10:00:00-03:00"),
                mensagem(humanoRecente, AutorMensagem.CLIENTE, "h2", "2026-12-16T11:00:00-03:00"),
                mensagem(botAntigo, AutorMensagem.CLIENTE, "b1", "2026-12-16T09:00:00-03:00"),
                mensagem(botRecente, AutorMensagem.BOT, "b2", "2026-12-16T12:00:00-03:00"));
        stubQuadro(List.of(humanoSemMensagem, botSemMensagem, humanoAntigo, botAntigo, humanoRecente, botRecente),
                ultimas, List.of(), resumos(humanoAntigo, humanoRecente, humanoSemMensagem, botAntigo, botRecente,
                        botSemMensagem));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(ids(quadro.humano())).containsExactly(humanoRecente.getId(), humanoAntigo.getId(),
                humanoSemMensagem.getId());
        assertThat(ids(quadro.bot())).containsExactly(botRecente.getId(), botAntigo.getId(),
                botSemMensagem.getId());
    }

    @Test
    @DisplayName("T06 nome do cartão: nome, depois nome do perfil, depois telefone; branco conta como ausente")
    void deveUsarNomePerfilEDepoisTelefone_quandoClienteSemNome() {
        Conversa comNome = conversa(EstadoConversa.BOT);
        Conversa nomeEmBranco = conversa(EstadoConversa.BOT);
        Conversa soTelefone = conversa(EstadoConversa.BOT);
        stubQuadro(List.of(comNome, nomeEmBranco, soTelefone), List.of(), List.of(), List.of(
                resumo(comNome, "Maria", "Perfil Maria", "5511911111111"),
                resumo(nomeEmBranco, "   ", "Perfil Joao", "5511922222222"),
                resumo(soTelefone, null, "", "5511933333333")));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot()).extracting(ConversaNoQuadro::conversaId, ConversaNoQuadro::nome,
                ConversaNoQuadro::telefone).containsExactlyInAnyOrder(
                        tuple(comNome.getId(), "Maria", "5511911111111"),
                        tuple(nomeEmBranco.getId(), "Perfil Joao", "5511922222222"),
                        tuple(soTelefone.getId(), "5511933333333", "5511933333333"));
    }

    @Test
    @DisplayName("T07 última mensagem do cartão traz texto, autor e data; aqui a última é do bot")
    void deveMontarUltimaMensagemComAutor_quandoUltimaEhDoBot() {
        Conversa bot = conversa(EstadoConversa.BOT);
        MensagemConversa ultima = mensagem(bot, AutorMensagem.BOT, "posso ajudar?", "2026-12-16T12:00:00-03:00");
        stubQuadro(List.of(bot), List.of(ultima), List.of(), resumos(bot));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot().get(0).ultimaMensagem()).isEqualTo(new UltimaMensagem("posso ajudar?",
                AutorMensagem.BOT, OffsetDateTime.parse("2026-12-16T12:00:00-03:00")));
    }

    @Test
    @DisplayName("T07 conversa sem mensagem tem a última mensagem nula")
    void deveDevolverUltimaMensagemNula_quandoConversaSemMensagem() {
        Conversa bot = conversa(EstadoConversa.BOT);
        stubQuadro(List.of(bot), List.of(), List.of(), resumos(bot));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot().get(0).ultimaMensagem()).isNull();
    }

    @Test
    @DisplayName("Empate na data da última mensagem não duplica o cartão: fica uma mensagem")
    void deveManterUmaMensagem_quandoDuasEmpatamNaUltimaData() {
        Conversa bot = conversa(EstadoConversa.BOT);
        List<MensagemConversa> empate = List.of(
                mensagem(bot, AutorMensagem.CLIENTE, "oi", "2026-12-16T12:00:00-03:00"),
                mensagem(bot, AutorMensagem.BOT, "olá", "2026-12-16T12:00:00-03:00"));
        stubQuadro(List.of(bot), empate, List.of(), resumos(bot));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot()).hasSize(1);
        assertThat(quadro.bot().get(0).ultimaMensagem()).isNotNull();
    }

    @Test
    @DisplayName("RN05 o pedido do cartão é o do chamado mais recente da conversa")
    void deveUsarPedidoDoChamadoMaisRecente_quandoHaDoisChamados() {
        Conversa humano = conversa(EstadoConversa.HUMANO);
        UUID pedidoRecente = UUID.randomUUID();
        List<Chamado> doChamados = List.of(chamadoDa(humano, pedidoRecente, "2026-12-16T12:00:00-03:00"),
                chamadoDa(humano, PEDIDO, "2026-12-15T12:00:00-03:00"));
        stubQuadro(List.of(humano), List.of(), doChamados, resumos(humano));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.humano().get(0).pedidoId()).isEqualTo(pedidoRecente);
    }

    @Test
    @DisplayName("RN05 chamado mais recente sem pedido deixa o pedido nulo, mesmo com pedido num chamado antigo")
    void devePedidoNulo_quandoChamadoMaisRecenteSemPedido() {
        Conversa humano = conversa(EstadoConversa.HUMANO);
        List<Chamado> doChamados = List.of(chamadoDa(humano, null, "2026-12-16T12:00:00-03:00"),
                chamadoDa(humano, PEDIDO, "2026-12-15T12:00:00-03:00"));
        stubQuadro(List.of(humano), List.of(), doChamados, resumos(humano));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.humano().get(0).pedidoId()).isNull();
    }

    @Test
    @DisplayName("RN05 conversa sem chamado tem o pedido nulo")
    void devePedidoNulo_quandoSemChamado() {
        Conversa bot = conversa(EstadoConversa.BOT);
        stubQuadro(List.of(bot), List.of(), List.of(), resumos(bot));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot().get(0).pedidoId()).isNull();
    }

    @Test
    @DisplayName("Cliente que não volta do lote de resumos é inconsistência e falha o quadro")
    void deveLancarIllegalState_quandoClienteDaConversaNaoVoltaDosResumos() {
        Conversa bot = conversa(EstadoConversa.BOT);
        stubQuadro(List.of(bot), List.of(), List.of(), List.of());

        assertThatThrownBy(() -> service.quadro(EMPRESA, DESDE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("T03 detalhe aguardando humano: só estado, pedido e motivos e data do chamado mais recente")
    void deveDevolverDetalheComDadosDoChamado_quandoConversaAguardaHumano() {
        Conversa conversa = conversa(EstadoConversa.AGUARDANDO_HUMANO);
        Chamado chamado = chamadoDa(conversa, PEDIDO, "2026-12-16T12:01:00-03:00");
        chamado.acrescentar(MotivoChamado.PEDIDO_FINALIZADO, null);
        when(conversas.findByEmpresaIdAndId(EMPRESA, conversa.getId())).thenReturn(Optional.of(conversa));
        when(chamados.maisRecenteDaConversa(EMPRESA, conversa.getId())).thenReturn(Optional.of(chamado));

        Optional<ConversaDetalhe> detalhe = service.detalhe(EMPRESA, conversa.getId());

        assertThat(detalhe).contains(new ConversaDetalhe(conversa.getId(), EstadoConversa.AGUARDANDO_HUMANO, PEDIDO,
                List.of(MotivoChamado.CLIENTE_PEDIU, MotivoChamado.PEDIDO_FINALIZADO),
                OffsetDateTime.parse("2026-12-16T12:01:00-03:00")));
        assertThatThrownBy(() -> detalhe.get().motivos().add(MotivoChamado.FALHA_TECNICA))
                .isInstanceOf(UnsupportedOperationException.class);
        verifyNoInteractions(mensagens, clientes);
    }

    @Test
    @DisplayName("T04 detalhe em BOT sem chamado: motivos vazios, data do chamado e pedido nulos")
    void deveDevolverDetalheSemDadosDeChamado_quandoConversaEmBot() {
        Conversa conversa = conversa(EstadoConversa.BOT);
        when(conversas.findByEmpresaIdAndId(EMPRESA, conversa.getId())).thenReturn(Optional.of(conversa));
        when(chamados.maisRecenteDaConversa(EMPRESA, conversa.getId())).thenReturn(Optional.empty());

        ConversaDetalhe detalhe = service.detalhe(EMPRESA, conversa.getId()).orElseThrow();

        assertThat(detalhe.estado()).isEqualTo(EstadoConversa.BOT);
        assertThat(detalhe.motivos()).isEmpty();
        assertThatThrownBy(() -> detalhe.motivos().add(MotivoChamado.FALHA_TECNICA))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(detalhe.chamadoCriadoEm()).isNull();
        assertThat(detalhe.pedidoId()).isNull();
    }

    @Test
    @DisplayName("RN02 conversa que não é da empresa (ou não existe) devolve vazio sem consultar o chamado")
    void deveDevolverVazio_quandoConversaNaoEhDaEmpresa() {
        when(conversas.findByEmpresaIdAndId(EMPRESA, CONVERSA)).thenReturn(Optional.empty());

        assertThat(service.detalhe(EMPRESA, CONVERSA)).isEmpty();
        verifyNoInteractions(mensagens, chamados, clientes);
    }

    @Test
    @DisplayName("T17 assumir move para HUMANO, atende o chamado aberto e publica CONVERSA_ASSUMIDA com o chamado")
    void deveMoverParaHumanoEPublicarConversaAssumida_quandoUpdateDevolveOCliente() {
        when(conversas.assumir(EMPRESA, CONVERSA)).thenReturn(Optional.of(CLIENTE));
        when(chamados.atenderAberto(EMPRESA, CONVERSA)).thenReturn(Optional.of(CHAMADO));

        service.assumir(EMPRESA, CONVERSA);

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, EMPRESA, CLIENTE, CHAMADO));
        verify(conversas, never()).findByEmpresaIdAndId(any(), any());
        verify(conversas, never()).existsByEmpresaIdAndId(any(), any());
    }

    @Test
    @DisplayName("T17b assumir sem chamado aberto publica CONVERSA_ASSUMIDA com o chamado nulo")
    void deveAssumirSemChamadoNoEvento_quandoNaoHaChamadoAberto() {
        when(conversas.assumir(EMPRESA, CONVERSA)).thenReturn(Optional.of(CLIENTE));
        when(chamados.atenderAberto(EMPRESA, CONVERSA)).thenReturn(Optional.empty());

        service.assumir(EMPRESA, CONVERSA);

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, EMPRESA, CLIENTE, null));
    }

    @Test
    @DisplayName("T18 assumir recusa com 409 quando o UPDATE não afeta linha e a conversa existe na empresa")
    void deveLancarNaoAguardaAtendente_quandoUpdateSemLinhaEConversaExiste() {
        when(conversas.assumir(EMPRESA, CONVERSA)).thenReturn(Optional.empty());
        when(conversas.existsByEmpresaIdAndId(EMPRESA, CONVERSA)).thenReturn(true);

        assertThatThrownBy(() -> service.assumir(EMPRESA, CONVERSA))
                .isInstanceOf(ConversaNaoAguardaAtendenteException.class)
                .hasMessage("Esta conversa não está aguardando atendente");
        verifyNoInteractions(eventos, chamados);
    }

    @Test
    @DisplayName("T19 assumir recusa com 404 quando o UPDATE não afeta linha e a conversa não existe na empresa")
    void deveLancarNaoEncontrada_quandoUpdateSemLinhaEConversaNaoExisteNaEmpresa() {
        when(conversas.assumir(EMPRESA, CONVERSA)).thenReturn(Optional.empty());
        when(conversas.existsByEmpresaIdAndId(EMPRESA, CONVERSA)).thenReturn(false);

        assertThatThrownBy(() -> service.assumir(EMPRESA, CONVERSA))
                .isInstanceOf(ConversaNaoEncontradaException.class)
                .hasMessage("Conversa não encontrada.");
        verifyNoInteractions(eventos, chamados);
    }

    @Test
    @DisplayName("Empresa sem conversas no quadro devolve três listas vazias sem consultar mais nada")
    void deveDevolverTresListasVazias_quandoEmpresaSemConversas() {
        when(conversas.doQuadro(EMPRESA, DESDE)).thenReturn(List.of());

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.aguardandoHumano()).isEmpty();
        assertThat(quadro.humano()).isEmpty();
        assertThat(quadro.bot()).isEmpty();
        verifyNoInteractions(mensagens, chamados, clientes);
    }

    @Test
    @DisplayName("T25 cancelar com a conversa em HUMANO e o chamado ATENDIDO: volta ao bot, encerra e publica CHAMADO_ENCERRADO")
    void deveDevolverAoBotEEncerrarChamado_quandoPedidoCancelado() {
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.of(CONVERSA));
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of(CHAMADO));

        service.aoCancelarPedido(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T26 conversa já em BOT e sem chamado: nada muda e nenhum evento é publicado")
    void naoDevePublicarEvento_quandoNadaMudouAoEncerrarOAtendimento() {
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.empty());
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of());

        service.aoCancelarPedido(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos, never()).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("T27 conversa já em BOT com chamado aberto sobrando: encerra o chamado e publica o evento com o id dele")
    void devePublicarEvento_quandoSoOChamadoMudou() {
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.empty());
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of(CHAMADO));

        service.aoCancelarPedido(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T27b só a conversa voltou ao bot, sem chamado a encerrar: publica o evento com chamadoId nulo")
    void devePublicarEventoSemChamado_quandoSoAConversaMudou() {
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.of(CONVERSA));
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of());

        service.aoCancelarPedido(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, EMPRESA, CLIENTE, null));
    }

    @Test
    @DisplayName("T25 com mais de um chamado encerrado, o evento leva o último da lista")
    void devePublicarOUltimoChamadoEncerrado_quandoEncerraMaisDeUm() {
        UUID outro = UUID.randomUUID();
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.of(CONVERSA));
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of(outro, CHAMADO));

        service.aoCancelarPedido(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T28 concluir tem o mesmo efeito do cancelar na conversa e nos chamados")
    void deveDevolverAoBotEEncerrarChamado_quandoPedidoConcluido() {
        conversaExistente();
        when(conversas.devolverAoBot(EMPRESA, CONVERSA)).thenReturn(Optional.of(CONVERSA));
        when(chamados.encerrarDaConversa(EMPRESA, CONVERSA)).thenReturn(List.of(CHAMADO));

        service.aoConcluirPedido(new PedidoConcluido(PEDIDO, EMPRESA, CLIENTE));

        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T29 o pedido do cartão ignora chamado ENCERRADO: conversa só com chamado encerrado fica sem pedido")
    void devePedidoNulo_quandoUnicoChamadoEstaEncerrado() {
        Conversa bot = conversa(EstadoConversa.BOT);
        Chamado encerrado = chamadoDa(bot, PEDIDO, "2026-12-16T12:00:00-03:00");
        ReflectionTestUtils.setField(encerrado, "status", StatusChamado.ENCERRADO);
        stubQuadro(List.of(bot), List.of(), List.of(encerrado), resumos(bot));

        Quadro quadro = service.quadro(EMPRESA, DESDE);

        assertThat(quadro.bot().get(0).pedidoId()).isNull();
    }
}
