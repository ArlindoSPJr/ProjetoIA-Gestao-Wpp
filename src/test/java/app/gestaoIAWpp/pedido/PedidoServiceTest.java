package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.carrinho.CarrinhoResumo;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.carrinho.ItemCarrinhoResumo;
import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.comum.ErroDeNegocio;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PedidoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final UUID CARRINHO = UUID.randomUUID();
    private static final UUID PEDIDO = UUID.randomUUID();
    private static final UUID ENTREGA_ID = UUID.randomUUID();
    private static final UUID PAGAMENTO_ID = UUID.randomUUID();
    private static final int NUMERO = 7;

    @Mock
    FormaEntregaRepository entregas;

    @Mock
    FormaPagamentoRepository pagamentos;

    @Mock
    PedidoRepository pedidos;

    @Mock
    PedidoEnderecoRepository enderecos;

    @Mock
    CarrinhoService carrinho;

    @Mock
    ClienteService clientes;

    @Mock
    ApplicationEventPublisher eventos;

    PedidoService service;

    @BeforeEach
    void montarServico() {
        service = new PedidoService(entregas, pagamentos, pedidos, enderecos, carrinho, clientes, eventos);
    }

    private static Endereco enderecoSujo() {
        return new Endereco("01310-100", " Avenida Paulista ", "1000", " ", "Bela Vista", "São Paulo", " sp ");
    }

    private static Endereco enderecoNormalizado() {
        return new Endereco("01310100", "Avenida Paulista", "1000", null, "Bela Vista", "São Paulo", "SP");
    }

    private static Endereco enderecoComCepInvalido() {
        return new Endereco("123", "Avenida Paulista", "1000", null, "Bela Vista", "São Paulo", "SP");
    }

    private void carrinhoComItens() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(
                List.of(new ItemCarrinhoResumo(UUID.randomUUID(), "Camisa Básica (Preta / M)",
                        new BigDecimal("49.90"), 1, true)),
                new BigDecimal("49.90")));
    }

    private void entregaEncontrada(boolean exigeEndereco) {
        when(entregas.findByIdAndEmpresaIdAndAtivoTrue(ENTREGA_ID, EMPRESA))
                .thenReturn(Optional.of(formaDeEntrega(exigeEndereco)));
    }

    private static FormaEntrega formaDeEntrega(boolean exigeEndereco) {
        FormaEntrega forma = new FormaEntrega();
        ReflectionTestUtils.setField(forma, "id", ENTREGA_ID);
        ReflectionTestUtils.setField(forma, "nome", "Entrega própria");
        ReflectionTestUtils.setField(forma, "exigeEndereco", exigeEndereco);
        return forma;
    }

    private void pagamentoEncontrado() {
        when(pagamentos.findByIdAndEmpresaIdAndAtivoTrue(PAGAMENTO_ID, EMPRESA))
                .thenReturn(Optional.of(formaDePagamento()));
    }

    private static FormaPagamento formaDePagamento() {
        FormaPagamento forma = new FormaPagamento();
        ReflectionTestUtils.setField(forma, "id", PAGAMENTO_ID);
        ReflectionTestUtils.setField(forma, "nome", "Pix");
        return forma;
    }

    private void saveAtribuiId() {
        when(pedidos.proximoNumero(EMPRESA)).thenReturn(NUMERO);
        when(pedidos.save(any(Pedido.class))).thenAnswer(inv -> {
            Pedido pedido = inv.getArgument(0);
            ReflectionTestUtils.setField(pedido, "id", PEDIDO);
            return pedido;
        });
    }

    private PedidoResumo finalizar(Endereco endereco) {
        return service.finalizar(EMPRESA, CLIENTE, new NovoPedido(ENTREGA_ID, endereco, PAGAMENTO_ID));
    }

    private PedidoIncompletoException pendenciasAoFinalizar(NovoPedido novo) {
        PedidoIncompletoException lancada = catchThrowableOfType(PedidoIncompletoException.class,
                () -> service.finalizar(EMPRESA, CLIENTE, novo));
        assertThat(lancada).isNotNull();
        return lancada;
    }

    private void nadaSalvoNemPublicado() {
        verify(pedidos, never()).save(any());
        verify(pedidos, never()).proximoNumero(any());
        verify(carrinho, never()).converter(any(), any());
        verifyNoInteractions(enderecos, eventos);
    }

    @Test
    @DisplayName("T01 pedido completo com endereço grava pedido e endereço normalizado e publica PedidoFinalizado")
    void deveGravarPedidoEEnderecoNormalizadoEPublicarEvento_quandoPedidoCompletoComEndereco() {
        carrinhoComItens();
        entregaEncontrada(true);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(enderecoSujo());

        ArgumentCaptor<Pedido> pedidoSalvo = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidos).save(pedidoSalvo.capture());
        assertThat(pedidoSalvo.getValue()).extracting("empresaId", "clienteId", "carrinhoId", "formaEntregaId",
                "formaPagamentoId", "status", "numero")
                .containsExactly(EMPRESA, CLIENTE, CARRINHO, ENTREGA_ID, PAGAMENTO_ID,
                        StatusPedido.AGUARDANDO_VALIDACAO, NUMERO);

        ArgumentCaptor<PedidoEndereco> enderecoSalvo = ArgumentCaptor.forClass(PedidoEndereco.class);
        verify(enderecos).save(enderecoSalvo.capture());
        Endereco esperado = enderecoNormalizado();
        assertThat(enderecoSalvo.getValue()).extracting("pedidoId", "cep", "logradouro", "numero", "complemento",
                "bairro", "cidade", "uf")
                .containsExactly(PEDIDO, esperado.cep(), esperado.logradouro(), esperado.numero(),
                        esperado.complemento(), esperado.bairro(), esperado.cidade(), esperado.uf());

        ArgumentCaptor<PedidoFinalizado> evento = ArgumentCaptor.forClass(PedidoFinalizado.class);
        verify(eventos).publishEvent(evento.capture());
        assertThat(evento.getValue()).isEqualTo(new PedidoFinalizado(PEDIDO, EMPRESA, CLIENTE));

        assertThat(resumo).isEqualTo(new PedidoResumo(PEDIDO, NUMERO,
                StatusPedido.AGUARDANDO_VALIDACAO, "Entrega própria", "Pix", enderecoNormalizado()));
    }

    @Test
    @DisplayName("T18 finalizar converte o carrinho do pedido depois de gravar e antes de publicar o evento")
    void deveConverterOCarrinho_quandoFinalizaPedidoCompleto() {
        carrinhoComItens();
        entregaEncontrada(false);
        pagamentoEncontrado();
        saveAtribuiId();

        finalizar(null);

        InOrder ordem = inOrder(pedidos, carrinho, eventos);
        ordem.verify(pedidos).save(any(Pedido.class));
        ordem.verify(carrinho).converter(EMPRESA, CARRINHO);
        ordem.verify(eventos).publishEvent(any(PedidoFinalizado.class));
    }

    @Test
    @DisplayName("T02 forma que não exige endereço, sem endereço, grava só o pedido")
    void deveGravarSoOPedido_quandoFormaNaoExigeEnderecoESemEndereco() {
        carrinhoComItens();
        entregaEncontrada(false);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(null);

        verify(pedidos).save(any(Pedido.class));
        verifyNoInteractions(enderecos);
        assertThat(resumo.endereco()).isNull();
        assertThat(resumo.formaEntrega()).isEqualTo("Entrega própria");
    }

    @Test
    @DisplayName("T03 forma que não exige endereço ignora o endereço informado, mesmo inválido")
    void deveIgnorarEndereco_quandoFormaNaoExigeEndereco() {
        carrinhoComItens();
        entregaEncontrada(false);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(enderecoComCepInvalido());

        verifyNoInteractions(enderecos);
        assertThat(resumo.endereco()).isNull();
    }

    @Test
    @DisplayName("T04 sem carrinho aberto falta 'itens no carrinho' e o carrinho não é lido")
    void devePendenciarItens_quandoNaoHaCarrinhoAberto() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());
        entregaEncontrada(false);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho");
        verify(carrinho, never()).ver(any(), any());
    }

    @Test
    @DisplayName("T04 carrinho aberto sem itens falta 'itens no carrinho'")
    void devePendenciarItens_quandoCarrinhoAbertoSemItens() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(List.of(), BigDecimal.ZERO));
        entregaEncontrada(false);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho");
    }

    @Test
    @DisplayName("T05 forma de entrega nula falta 'forma de entrega' sem consultar o repositório")
    void devePendenciarEntrega_quandoIdDaEntregaNulo() {
        carrinhoComItens();
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(null, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de entrega");
        verifyNoInteractions(entregas);
    }

    @Test
    @DisplayName("T06 forma de entrega inexistente, inativa ou de outra empresa não checa o endereço")
    void devePendenciarEntrega_quandoRepositorioNaoEncontraAForma() {
        carrinhoComItens();
        pagamentoEncontrado();
        when(entregas.findByIdAndEmpresaIdAndAtivoTrue(ENTREGA_ID, EMPRESA)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(
                new NovoPedido(ENTREGA_ID, enderecoComCepInvalido(), PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de entrega");
    }

    @Test
    @DisplayName("T07 forma de pagamento nula falta 'forma de pagamento' sem consultar o repositório")
    void devePendenciarPagamento_quandoIdDoPagamentoNulo() {
        carrinhoComItens();
        entregaEncontrada(false);

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, null));

        assertThat(e.getPendencias()).containsExactly("forma de pagamento");
        verifyNoInteractions(pagamentos);
    }

    @Test
    @DisplayName("T08 forma de pagamento inexistente, inativa ou de outra empresa falta 'forma de pagamento'")
    void devePendenciarPagamento_quandoRepositorioNaoEncontraAForma() {
        carrinhoComItens();
        entregaEncontrada(false);
        when(pagamentos.findByIdAndEmpresaIdAndAtivoTrue(PAGAMENTO_ID, EMPRESA)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de pagamento");
    }

    @Test
    @DisplayName("T09 forma que exige endereço sem endereço falta 'endereço de entrega'")
    void devePendenciarEndereco_quandoFormaExigeEEnderecoNulo() {
        carrinhoComItens();
        entregaEncontrada(true);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("endereço de entrega");
    }

    @Test
    @DisplayName("Problema do endereço entra na lista entre a forma de entrega e a de pagamento, na ordem da RN02")
    void devePosicionarPendenciaDoEnderecoAntesDoPagamento_quandoEnderecoInvalido() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());
        entregaEncontrada(true);

        PedidoIncompletoException e = pendenciasAoFinalizar(
                new NovoPedido(ENTREGA_ID, enderecoComCepInvalido(), null));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho", "CEP inválido", "forma de pagamento");
    }

    @Test
    @DisplayName("T14 tudo faltando lista as três pendências na ordem, com a mensagem completa, e não grava nada")
    void deveListarTodasAsPendencias_quandoNadaFoiInformado() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(null, null, null));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho", "forma de entrega", "forma de pagamento");
        assertThat(e).hasMessage(
                "Para finalizar o pedido, falta: itens no carrinho, forma de entrega, forma de pagamento.");
        nadaSalvoNemPublicado();
    }

    @Test
    @DisplayName("T15 cliente com pedido aguardando validação não finaliza outro e nada é gravado")
    void deveRecusar_quandoClienteJaTemPedidoAguardandoValidacao() {
        when(pedidos.existsByEmpresaIdAndClienteIdAndStatus(EMPRESA, CLIENTE, StatusPedido.AGUARDANDO_VALIDACAO))
                .thenReturn(true);

        assertThatThrownBy(() -> finalizar(enderecoSujo()))
                .isInstanceOf(PedidoJaAguardandoValidacaoException.class);

        nadaSalvoNemPublicado();
        verifyNoInteractions(carrinho);
    }

    private static ItemCarrinhoResumo itemDe(String nome, boolean disponivel) {
        return new ItemCarrinhoResumo(UUID.randomUUID(), nome, new BigDecimal("50.00"), 1, disponivel);
    }

    @Test
    @DisplayName("T59 finalizar com item fora de venda é recusado com os nomes, antes das pendências, e não grava nada")
    void deveRecusarComOsNomes_quandoCarrinhoTemItemIndisponivel() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(
                List.of(itemDe("Camisa Polo (Azul / M)", false), itemDe("Boné Ajustável", true)),
                new BigDecimal("50.00")));

        assertThatThrownBy(() -> service.finalizar(EMPRESA, CLIENTE, new NovoPedido(null, null, null)))
                .isInstanceOf(ItensIndisponiveisException.class)
                .isInstanceOf(ErroDeNegocio.class)
                .hasMessage("Camisa Polo (Azul / M) não está mais disponível. Remova do carrinho antes de finalizar.");

        nadaSalvoNemPublicado();
        verify(carrinho, never()).converter(any(), any());
    }

    @Test
    @DisplayName("T59 com mais de um item fora de venda a mensagem lista todos no plural")
    void deveListarTodosNoPlural_quandoHaVariosItensIndisponiveis() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(
                List.of(itemDe("Camisa Polo (Azul / M)", false), itemDe("Boné Ajustável", false)), BigDecimal.ZERO));

        assertThatThrownBy(() -> finalizar(null)).hasMessage(
                "Camisa Polo (Azul / M), Boné Ajustável não estão mais disponíveis. Remova do carrinho antes de finalizar.");
    }

    @Test
    @DisplayName("T60 validar com item fora de venda dá 409 com o nome, antes da checagem do frete, sem UPDATE")
    void deveRecusarValidarAntesDoFrete_quandoPedidoTemItemIndisponivel() {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA))
                .thenReturn(Optional.of(pedidoComStatus(StatusPedido.AGUARDANDO_VALIDACAO, null, null)));
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, new CarrinhoResumo(
                List.of(itemDe("Camisa Polo (Azul / M)", false)), BigDecimal.ZERO)));

        // frete nulo seria 400 numa entrega: o item indisponível é checado antes.
        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, null))
                .isInstanceOf(ItensIndisponiveisException.class)
                .hasMessage("Há itens que não estão mais à venda: Camisa Polo (Azul / M).");

        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    private static Pedido pedidoNumerado(int numero, UUID entregaId, UUID pagamentoId) {
        Pedido pedido = new Pedido(EMPRESA, CLIENTE, CARRINHO, entregaId, pagamentoId, numero);
        ReflectionTestUtils.setField(pedido, "id", UUID.randomUUID());
        return pedido;
    }

    private static FormaEntrega entregaNomeada(UUID id, String nome) {
        FormaEntrega forma = new FormaEntrega();
        ReflectionTestUtils.setField(forma, "id", id);
        ReflectionTestUtils.setField(forma, "nome", nome);
        return forma;
    }

    private static FormaPagamento pagamentoNomeado(UUID id, String nome) {
        FormaPagamento forma = new FormaPagamento();
        ReflectionTestUtils.setField(forma, "id", id);
        ReflectionTestUtils.setField(forma, "nome", nome);
        return forma;
    }

    @Test
    @DisplayName("resumo devolve vazio sem consultar as formas quando o pedido não é da empresa")
    void deveDevolverVazioSemConsultarFormas_quandoPedidoNaoEhDaEmpresa() {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(Optional.empty());

        assertThat(service.resumo(EMPRESA, PEDIDO)).isEmpty();

        verifyNoInteractions(entregas, pagamentos);
    }

    @Test
    @DisplayName("resumo monta numero, status e nomes das formas do pedido da empresa, sem endereço")
    void deveMontarResumoComNomesDasFormas_quandoPedidoDaEmpresa() {
        Pedido pedido = pedidoNumerado(3, ENTREGA_ID, PAGAMENTO_ID);
        when(pedidos.findByIdAndEmpresaId(pedido.getId(), EMPRESA)).thenReturn(Optional.of(pedido));
        when(entregas.findByIdAndEmpresaId(ENTREGA_ID, EMPRESA))
                .thenReturn(Optional.of(entregaNomeada(ENTREGA_ID, "Entrega própria")));
        when(pagamentos.findByIdAndEmpresaId(PAGAMENTO_ID, EMPRESA))
                .thenReturn(Optional.of(pagamentoNomeado(PAGAMENTO_ID, "Pix")));

        Optional<PedidoResumo> resumo = service.resumo(EMPRESA, pedido.getId());

        assertThat(resumo).contains(
                new PedidoResumo(pedido.getId(), 3, StatusPedido.AGUARDANDO_VALIDACAO, "Entrega própria", "Pix", null));
    }

    private static final UUID PEDIDO_B = UUID.randomUUID();
    private static final UUID CARRINHO_B = UUID.randomUUID();
    private static final UUID CLIENTE_B = UUID.randomUUID();
    private static final OffsetDateTime CRIADO_EM = OffsetDateTime.parse("2026-12-16T18:02:00-03:00");

    private static Pedido pedidoDaLista(UUID id, int numero, UUID clienteId, UUID carrinhoId, BigDecimal valorTotal) {
        Pedido pedido = new Pedido(EMPRESA, clienteId, carrinhoId, ENTREGA_ID, PAGAMENTO_ID, numero);
        ReflectionTestUtils.setField(pedido, "id", id);
        ReflectionTestUtils.setField(pedido, "valorTotal", valorTotal);
        ReflectionTestUtils.setField(pedido, "criadoEm", CRIADO_EM);
        return pedido;
    }

    private static CarrinhoResumo carrinhoDe(String preco, int quantidade) {
        ItemCarrinhoResumo item = new ItemCarrinhoResumo(UUID.randomUUID(), "Camisa Básica (Preta / M)",
                new BigDecimal(preco), quantidade, true);
        return new CarrinhoResumo(List.of(item), item.subtotal());
    }

    private static ClienteResumo clienteComPerfil(UUID id) {
        return new ClienteResumo(id, "BR.SIM5511", "5511999990000", null, "ana_s");
    }

    @Test
    @DisplayName("T19 linha da lista usa o valor_total gravado, não a soma dos itens a preço atual")
    void deveUsarOTotalGravado_quandoPedidoJaFoiValidado() {
        Pedido gravado = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, new BigDecimal("115.00"));
        Pedido semTotal = pedidoDaLista(PEDIDO_B, 6, CLIENTE_B, CARRINHO_B, null);
        when(pedidos.pagina(eq(EMPRESA), isNull(), any(Pageable.class))).thenReturn(List.of(gravado, semTotal));
        when(pedidos.contar(EMPRESA, null)).thenReturn(2L);
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(
                CARRINHO, carrinhoDe("60.00", 2), CARRINHO_B, carrinhoDe("49.90", 2)));
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(
                CLIENTE, clienteComPerfil(CLIENTE), CLIENTE_B, clienteComPerfil(CLIENTE_B)));

        PaginaPedidos pagina = service.listar(EMPRESA, null, 0);

        assertThat(pagina.pedidos()).extracting(PedidoNaLista::id).containsExactly(PEDIDO, PEDIDO_B);
        assertThat(pagina.pedidos().get(0)).isEqualTo(new PedidoNaLista(PEDIDO, 7, "ana_s", 2,
                new BigDecimal("115.00"), StatusPedido.AGUARDANDO_VALIDACAO, CRIADO_EM));
        assertThat(pagina.totalPedidos()).isEqualTo(2);
    }

    @Test
    @DisplayName("T20 linha da lista sem valor_total soma os itens a preço atual e as quantidades")
    void deveSomarOsItens_quandoPedidoSemTotalGravado() {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, null);
        when(pedidos.pagina(eq(EMPRESA), isNull(), any(Pageable.class))).thenReturn(List.of(pedido));
        when(pedidos.contar(EMPRESA, null)).thenReturn(1L);
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, carrinhoDe("49.90", 2)));
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CLIENTE, clienteComPerfil(CLIENTE)));

        PedidoNaLista linha = service.listar(EMPRESA, null, 0).pedidos().get(0);

        assertThat(linha.total()).isEqualTo(new BigDecimal("99.80"));
        assertThat(linha.quantidadeItens()).isEqualTo(2);
    }

    @Test
    @DisplayName("listar pede ao repositório a página, 10 por página, com o status e a empresa")
    void devePedirAPaginaCom10PorPaginaEOStatus_quandoListaComFiltro() {
        when(pedidos.pagina(eq(EMPRESA), eq(StatusPedido.CANCELADO), any(Pageable.class))).thenReturn(List.of());
        when(pedidos.contar(EMPRESA, StatusPedido.CANCELADO)).thenReturn(12L);

        PaginaPedidos pagina = service.listar(EMPRESA, StatusPedido.CANCELADO, 3);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(pedidos).pagina(eq(EMPRESA), eq(StatusPedido.CANCELADO), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(3);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pagina).isEqualTo(new PaginaPedidos(List.of(), 3, 12));
    }

    @Test
    @DisplayName("listar página cujo offset estoura o int devolve vazia com o total, sem consultar a página")
    void deveDevolverVaziaSemConsultarAPagina_quandoOffsetEstouraOInt() {
        when(pedidos.contar(EMPRESA, null)).thenReturn(12L);

        PaginaPedidos pagina = service.listar(EMPRESA, null, Integer.MAX_VALUE);

        assertThat(pagina).isEqualTo(new PaginaPedidos(List.of(), Integer.MAX_VALUE, 12));
        verify(pedidos, never()).pagina(any(), any(), any());
    }

    @Test
    @DisplayName("listar com o maior offset que cabe no int ainda consulta a página")
    void devePedirAPagina_quandoOffsetNoLimiteDoInt() {
        int ultimaPaginaValida = Integer.MAX_VALUE / PedidoService.TAMANHO_DA_PAGINA;
        when(pedidos.pagina(eq(EMPRESA), isNull(), any(Pageable.class))).thenReturn(List.of());
        when(pedidos.contar(EMPRESA, null)).thenReturn(12L);

        service.listar(EMPRESA, null, ultimaPaginaValida);

        verify(pedidos).pagina(eq(EMPRESA), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("listar página vazia não consulta carrinhos nem clientes")
    void deveDevolverVaziaSemConsultarCarrinhosNemClientes_quandoPaginaSemPedidos() {
        when(pedidos.pagina(eq(EMPRESA), isNull(), any(Pageable.class))).thenReturn(List.of());
        when(pedidos.contar(EMPRESA, null)).thenReturn(0L);

        service.listar(EMPRESA, null, 0);

        verifyNoInteractions(carrinho, clientes);
    }

    @Test
    @DisplayName("listar com carrinho do pedido fora do lote é inconsistência: IllegalStateException")
    void deveLancarIllegalState_quandoCarrinhoDoPedidoNaoVoltaDoLote() {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, null);
        when(pedidos.pagina(eq(EMPRESA), isNull(), any(Pageable.class))).thenReturn(List.of(pedido));
        when(pedidos.contar(EMPRESA, null)).thenReturn(1L);
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of());
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CLIENTE, clienteComPerfil(CLIENTE)));

        assertThatThrownBy(() -> service.listar(EMPRESA, null, 0)).isInstanceOf(IllegalStateException.class);
    }

    private void pedidoComFormasEResumos(Pedido pedido, boolean exigeEndereco, CarrinhoResumo itens) {
        when(pedidos.findByIdAndEmpresaId(pedido.getId(), EMPRESA)).thenReturn(Optional.of(pedido));
        when(entregas.findByIdAndEmpresaId(ENTREGA_ID, EMPRESA)).thenReturn(Optional.of(formaDeEntrega(exigeEndereco)));
        when(pagamentos.findByIdAndEmpresaId(PAGAMENTO_ID, EMPRESA)).thenReturn(Optional.of(formaDePagamento()));
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, itens));
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CLIENTE, clienteComPerfil(CLIENTE)));
    }

    @Test
    @DisplayName("detalhe devolve vazio sem consultar mais nada quando o pedido não é da empresa")
    void deveDevolverDetalheVazio_quandoPedidoNaoEhDaEmpresa() {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(Optional.empty());

        assertThat(service.detalhe(EMPRESA, PEDIDO)).isEmpty();

        verifyNoInteractions(entregas, pagamentos, carrinho, clientes, enderecos);
    }

    @Test
    @DisplayName("T20 detalhe de entrega com endereço, validado: frete e total gravados, itens e cliente")
    void deveMontarDetalheComEnderecoEFreteGravados_quandoPedidoValidadoComEntrega() {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, new BigDecimal("115.00"));
        ReflectionTestUtils.setField(pedido, "frete", new BigDecimal("15.00"));
        CarrinhoResumo itens = carrinhoDe("50.00", 2);
        pedidoComFormasEResumos(pedido, true, itens);
        when(enderecos.findByPedidoId(PEDIDO)).thenReturn(Optional.of(new PedidoEndereco(PEDIDO, enderecoNormalizado())));

        PedidoDetalhe detalhe = service.detalhe(EMPRESA, PEDIDO).orElseThrow();

        ItemCarrinhoResumo item = itens.itens().get(0);
        assertThat(detalhe).isEqualTo(new PedidoDetalhe(PEDIDO, 7, StatusPedido.AGUARDANDO_VALIDACAO, "Entrega própria",
                "Pix", true, enderecoNormalizado(), "ana_s", CRIADO_EM,
                List.of(new ItemPedido(item.varianteId(), item.nome(), new BigDecimal("50.00"), 2,
                        new BigDecimal("100.00"), true)),
                2, new BigDecimal("100.00"), new BigDecimal("15.00"), new BigDecimal("115.00")));
    }

    @Test
    @DisplayName("T20 detalhe de retirada ainda não validado: sem endereço nem frete, total é o subtotal dos itens")
    void deveUsarSubtotalComoTotalESemEndereco_quandoRetiradaSemValorGravado() {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, null);
        pedidoComFormasEResumos(pedido, false, carrinhoDe("49.90", 2));

        PedidoDetalhe detalhe = service.detalhe(EMPRESA, PEDIDO).orElseThrow();

        assertThat(detalhe.exigeEndereco()).isFalse();
        assertThat(detalhe.endereco()).isNull();
        assertThat(detalhe.frete()).isNull();
        assertThat(detalhe.subtotalItens()).isEqualTo(new BigDecimal("99.80"));
        assertThat(detalhe.total()).isEqualTo(new BigDecimal("99.80"));
        verifyNoInteractions(enderecos);
    }

    private static CarrinhoResumo carrinhoComUmForaDeVenda() {
        return new CarrinhoResumo(
                List.of(itemDe("Camisa Polo (Azul / M)", false), itemDe("Boné Ajustável", true)),
                new BigDecimal("50.00"));
    }

    @Test
    @DisplayName("T61 detalhe validado marca o item fora de venda e não muda subtotal nem total gravado")
    void deveSoMarcarOItem_quandoPedidoJaValidadoTemItemIndisponivel() {
        Pedido pedido = pedidoComStatus(StatusPedido.AGUARDANDO_PAGAMENTO, new BigDecimal("15.00"),
                new BigDecimal("115.00"));
        pedidoComFormasEResumos(pedido, false, carrinhoComUmForaDeVenda());

        PedidoDetalhe detalhe = service.detalhe(EMPRESA, PEDIDO).orElseThrow();

        assertThat(detalhe.itens()).extracting(ItemPedido::disponivel).containsExactly(false, true);
        assertThat(detalhe.subtotalItens()).isEqualTo(new BigDecimal("100.00"));
        assertThat(detalhe.total()).isEqualTo(new BigDecimal("115.00"));
    }

    @Test
    @DisplayName("T61 detalhe ainda não validado tira o item fora de venda do subtotal e do total")
    void deveTirarDoTotal_quandoPedidoAguardandoValidacaoTemItemIndisponivel() {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, null);
        pedidoComFormasEResumos(pedido, false, carrinhoComUmForaDeVenda());

        PedidoDetalhe detalhe = service.detalhe(EMPRESA, PEDIDO).orElseThrow();

        assertThat(detalhe.subtotalItens()).isEqualTo(new BigDecimal("50.00"));
        assertThat(detalhe.total()).isEqualTo(new BigDecimal("50.00"));
    }

    private static Pedido pedidoComStatus(StatusPedido status, BigDecimal frete, BigDecimal valorTotal) {
        Pedido pedido = pedidoDaLista(PEDIDO, 7, CLIENTE, CARRINHO, valorTotal);
        ReflectionTestUtils.setField(pedido, "status", status);
        ReflectionTestUtils.setField(pedido, "frete", frete);
        return pedido;
    }

    private void pedidoParaValidar(boolean exigeEndereco) {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA))
                .thenReturn(Optional.of(pedidoComStatus(StatusPedido.AGUARDANDO_VALIDACAO, null, null)));
        when(entregas.findByIdAndEmpresaId(ENTREGA_ID, EMPRESA)).thenReturn(Optional.of(formaDeEntrega(exigeEndereco)));
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, carrinhoDe("50.00", 2)));
    }

    /** Depois do UPDATE o serviço lê o pedido de novo: o segundo retorno é o pedido já gravado. */
    private void pedidoValidadoNaReleitura(boolean exigeEndereco, BigDecimal frete, BigDecimal total) {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA))
                .thenReturn(Optional.of(pedidoComStatus(StatusPedido.AGUARDANDO_VALIDACAO, null, null)),
                        Optional.of(pedidoComStatus(StatusPedido.AGUARDANDO_PAGAMENTO, frete, total)));
        when(entregas.findByIdAndEmpresaId(ENTREGA_ID, EMPRESA)).thenReturn(Optional.of(formaDeEntrega(exigeEndereco)));
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, carrinhoDe("50.00", 2)));
        when(pagamentos.findByIdAndEmpresaId(PAGAMENTO_ID, EMPRESA)).thenReturn(Optional.of(formaDePagamento()));
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CLIENTE, clienteComPerfil(CLIENTE)));
    }

    @Test
    @DisplayName("T01 validar entrega com frete 15,00 e itens 100,00 grava frete e total 115,00 e devolve AGUARDANDO_PAGAMENTO")
    void deveGravarFreteETotalEDevolverAguardandoPagamento_quandoEntregaComFreteValido() {
        pedidoValidadoNaReleitura(true, new BigDecimal("15.00"), new BigDecimal("115.00"));
        when(pedidos.validar(EMPRESA, PEDIDO, new BigDecimal("15.00"), new BigDecimal("115.00")))
                .thenReturn(1);
        when(enderecos.findByPedidoId(PEDIDO)).thenReturn(Optional.of(new PedidoEndereco(PEDIDO, enderecoNormalizado())));

        PedidoDetalhe detalhe = service.validar(EMPRESA, PEDIDO, new BigDecimal("15.00"));

        verify(pedidos).validar(EMPRESA, PEDIDO, new BigDecimal("15.00"), new BigDecimal("115.00"));
        assertThat(detalhe.status()).isEqualTo(StatusPedido.AGUARDANDO_PAGAMENTO);
        assertThat(detalhe.frete()).isEqualTo(new BigDecimal("15.00"));
        assertThat(detalhe.total()).isEqualTo(new BigDecimal("115.00"));
    }

    @Test
    @DisplayName("T02 validar retirada sem frete grava frete nulo e total igual à soma dos itens")
    void deveGravarFreteNuloETotalDosItens_quandoRetiradaSemFrete() {
        pedidoValidadoNaReleitura(false, null, new BigDecimal("100.00"));
        when(pedidos.validar(eq(EMPRESA), eq(PEDIDO), isNull(), eq(new BigDecimal("100.00"))))
                .thenReturn(1);

        PedidoDetalhe detalhe = service.validar(EMPRESA, PEDIDO, null);

        verify(pedidos).validar(eq(EMPRESA), eq(PEDIDO), isNull(), eq(new BigDecimal("100.00")));
        assertThat(detalhe.status()).isEqualTo(StatusPedido.AGUARDANDO_PAGAMENTO);
        assertThat(detalhe.frete()).isNull();
        assertThat(detalhe.total()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("T05 frete 0,00 na entrega é aceito: total igual à soma dos itens")
    void deveAceitarFreteZero_quandoEntrega() {
        pedidoValidadoNaReleitura(true, new BigDecimal("0.00"), new BigDecimal("100.00"));
        when(pedidos.validar(EMPRESA, PEDIDO, new BigDecimal("0.00"), new BigDecimal("100.00")))
                .thenReturn(1);

        service.validar(EMPRESA, PEDIDO, new BigDecimal("0.00"));

        verify(pedidos).validar(EMPRESA, PEDIDO, new BigDecimal("0.00"), new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("T07 frete 99999,99 na entrega é aceito")
    void deveAceitarFreteNoLimiteSuperior_quandoEntrega() {
        pedidoValidadoNaReleitura(true, new BigDecimal("99999.99"), new BigDecimal("100099.99"));
        when(pedidos.validar(EMPRESA, PEDIDO, new BigDecimal("99999.99"), new BigDecimal("100099.99")))
                .thenReturn(1);

        service.validar(EMPRESA, PEDIDO, new BigDecimal("99999.99"));

        verify(pedidos).validar(EMPRESA, PEDIDO, new BigDecimal("99999.99"), new BigDecimal("100099.99"));
    }

    @Test
    @DisplayName("T03 entrega sem frete é recusada com FreteInvalidoException, sem UPDATE")
    void deveRecusarComFreteInvalido_quandoEntregaSemFrete() {
        pedidoParaValidar(true);

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, null))
                .isInstanceOf(FreteInvalidoException.class)
                .hasMessage("Informe o frete da entrega.");

        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("T04 retirada com frete (mesmo 0,00) é recusada com FreteInvalidoException, sem UPDATE")
    void deveRecusarComFreteInvalido_quandoRetiradaComFrete() {
        pedidoParaValidar(false);

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, new BigDecimal("0.00")))
                .isInstanceOf(FreteInvalidoException.class)
                .hasMessage("Esta forma de entrega não tem frete.");

        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    @ParameterizedTest(name = "frete {0}: {1}")
    @CsvSource(delimiter = '|', value = {
            "-0.01|O frete deve estar entre 0,00 e 99.999,99.",
            "100000.00|O frete deve estar entre 0,00 e 99.999,99.",
            "10.001|O frete deve ter no máximo 2 casas decimais."})
    @DisplayName("T06/T08/T09 frete fora da faixa ou com mais de 2 casas é recusado, sem UPDATE")
    void deveRecusarComFreteInvalido_quandoFreteForaDaFaixaOuComCasasDemais(String frete, String mensagem) {
        pedidoParaValidar(true);

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, new BigDecimal(frete)))
                .isInstanceOf(FreteInvalidoException.class)
                .hasMessage(mensagem);

        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("T10 validar pedido inexistente ou de outra empresa lança PedidoNaoEncontradoException")
    void deveLancarNaoEncontrado_quandoPedidoNaoEhDaEmpresa() {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, new BigDecimal("15.00")))
                .isInstanceOf(PedidoNaoEncontradoException.class);

        verifyNoInteractions(entregas, carrinho);
        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("T11 validar fora de AGUARDANDO_VALIDACAO dá 409 mesmo com frete inválido: o 409 vem antes do 400")
    void deveLancarStatusNaoPermite_quandoPedidoNaoAguardaValidacaoEFreteInvalido() {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA))
                .thenReturn(Optional.of(pedidoComStatus(StatusPedido.AGUARDANDO_PAGAMENTO, null, null)));

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, new BigDecimal("-1")))
                .isInstanceOf(StatusPedidoNaoPermiteException.class)
                .hasMessage("Este pedido não está aguardando validação.");

        verifyNoInteractions(entregas, carrinho);
        verify(pedidos, never()).validar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("T12 corrida: o UPDATE condicional sem linha vira StatusPedidoNaoPermiteException e nada é relido")
    void deveLancarStatusNaoPermite_quandoUpdateCondicionalNaoAfetaLinha() {
        pedidoParaValidar(true);
        when(pedidos.validar(EMPRESA, PEDIDO, new BigDecimal("15.00"), new BigDecimal("115.00")))
                .thenReturn(0);

        assertThatThrownBy(() -> service.validar(EMPRESA, PEDIDO, new BigDecimal("15.00")))
                .isInstanceOf(StatusPedidoNaoPermiteException.class)
                .hasMessage("Este pedido não está aguardando validação.");

        verify(pedidos, times(1)).findByIdAndEmpresaId(PEDIDO, EMPRESA);
    }

    private static PedidoRepository.DoCancelamento cancelado() {
        return new PedidoRepository.DoCancelamento() {
            @Override
            public UUID getCarrinhoId() {
                return CARRINHO;
            }

            @Override
            public UUID getClienteId() {
                return CLIENTE;
            }
        };
    }

    /** O detalhe que o serviço devolve depois da ação: o pedido relido do banco já com o status novo. */
    private void pedidoRelidoCom(StatusPedido status) {
        when(pedidos.findByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(Optional.of(pedidoComStatus(status, null, null)));
        when(entregas.findByIdAndEmpresaId(ENTREGA_ID, EMPRESA)).thenReturn(Optional.of(formaDeEntrega(false)));
        when(pagamentos.findByIdAndEmpresaId(PAGAMENTO_ID, EMPRESA)).thenReturn(Optional.of(formaDePagamento()));
        when(carrinho.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CARRINHO, carrinhoDe("50.00", 2)));
        when(clientes.resumos(eq(EMPRESA), anyCollection())).thenReturn(Map.of(CLIENTE, clienteComPerfil(CLIENTE)));
    }

    @Test
    @DisplayName("T13 cancelar abandona o carrinho, publica PedidoCancelado depois e devolve o detalhe CANCELADO")
    void deveAbandonarCarrinhoPublicarEventoEDevolverCancelado_quandoCancelaPedidoQueAguardaValidacao() {
        when(pedidos.cancelar(EMPRESA, PEDIDO)).thenReturn(Optional.of(cancelado()));
        pedidoRelidoCom(StatusPedido.CANCELADO);

        PedidoDetalhe detalhe = service.cancelar(EMPRESA, PEDIDO);

        InOrder ordem = inOrder(carrinho, eventos);
        ordem.verify(carrinho).abandonar(EMPRESA, CARRINHO);
        ordem.verify(eventos).publishEvent(new PedidoCancelado(PEDIDO, EMPRESA, CLIENTE));
        assertThat(detalhe.status()).isEqualTo(StatusPedido.CANCELADO);
    }

    @Test
    @DisplayName("T14 cancelar sem linha afetada com o pedido existente é 409 e não abandona carrinho nem publica evento")
    void deveLancarStatusNaoPermite_quandoCancelarSemLinhaEPedidoExiste() {
        when(pedidos.cancelar(EMPRESA, PEDIDO)).thenReturn(Optional.empty());
        when(pedidos.existsByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(true);

        assertThatThrownBy(() -> service.cancelar(EMPRESA, PEDIDO))
                .isInstanceOf(StatusPedidoNaoPermiteException.class)
                .hasMessage("Este pedido não está aguardando validação.");

        verifyNoInteractions(carrinho, eventos);
    }

    @Test
    @DisplayName("T15 ação sem linha afetada com o pedido inexistente ou de outra empresa é PedidoNaoEncontradoException")
    void deveLancarNaoEncontrado_quandoAcaoSemLinhaEPedidoNaoExiste() {
        when(pedidos.cancelar(EMPRESA, PEDIDO)).thenReturn(Optional.empty());
        when(pedidos.concluir(EMPRESA, PEDIDO)).thenReturn(Optional.empty());
        when(pedidos.existsByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(false);

        assertThatThrownBy(() -> service.cancelar(EMPRESA, PEDIDO)).isInstanceOf(PedidoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.concluir(EMPRESA, PEDIDO)).isInstanceOf(PedidoNaoEncontradoException.class);

        verifyNoInteractions(carrinho, eventos);
    }

    @Test
    @DisplayName("T16 concluir publica PedidoConcluido, não toca o carrinho e devolve o detalhe CONCLUIDO")
    void devePublicarEventoSemTocarOCarrinho_quandoConcluiPedidoQueAguardaPagamento() {
        when(pedidos.concluir(EMPRESA, PEDIDO)).thenReturn(Optional.of(CLIENTE));
        pedidoRelidoCom(StatusPedido.CONCLUIDO);

        PedidoDetalhe detalhe = service.concluir(EMPRESA, PEDIDO);

        verify(eventos).publishEvent(new PedidoConcluido(PEDIDO, EMPRESA, CLIENTE));
        verify(carrinho, never()).abandonar(any(), any());
        verify(carrinho, never()).converter(any(), any());
        assertThat(detalhe.status()).isEqualTo(StatusPedido.CONCLUIDO);
    }

    @Test
    @DisplayName("T17 concluir sem linha afetada com o pedido existente é 409 e não publica evento")
    void deveLancarStatusNaoPermite_quandoConcluirSemLinhaEPedidoExiste() {
        when(pedidos.concluir(EMPRESA, PEDIDO)).thenReturn(Optional.empty());
        when(pedidos.existsByIdAndEmpresaId(PEDIDO, EMPRESA)).thenReturn(true);

        assertThatThrownBy(() -> service.concluir(EMPRESA, PEDIDO))
                .isInstanceOf(StatusPedidoNaoPermiteException.class)
                .hasMessage("Este pedido não está aguardando pagamento.");

        verifyNoInteractions(eventos);
    }
}
