package app.gestaoIAWpp.simulador;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.ai.AgenteAtendimento;
import app.gestaoIAWpp.ai.IteracaoTurnoResponse;
import app.gestaoIAWpp.ai.MemoriaResponse;
import app.gestaoIAWpp.ai.Notas;
import app.gestaoIAWpp.ai.AgenteResponse;
import app.gestaoIAWpp.ai.ToolPedidaResponse;
import app.gestaoIAWpp.atendimento.AtendimentoService;
import app.gestaoIAWpp.carrinho.CarrinhoResumo;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.carrinho.ItemCarrinhoResumo;
import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.conhecimento.ArquivoEnviado;
import app.gestaoIAWpp.conhecimento.ArquivoGrandeDemaisException;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conhecimento.DocumentoInvalidoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoEncontradoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoLidoException;
import app.gestaoIAWpp.conhecimento.DocumentoResumo;
import app.gestaoIAWpp.conhecimento.FalhaEmbeddingException;
import app.gestaoIAWpp.conhecimento.NovoDocumento;
import app.gestaoIAWpp.conhecimento.OrigemDocumento;
import app.gestaoIAWpp.conhecimento.ServicoExternoIndisponivelException;
import app.gestaoIAWpp.conhecimento.TextoPreparado;
import app.gestaoIAWpp.conhecimento.TipoArquivoNaoSuportadoException;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.empresa.NumeroNaoCadastradoException;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import app.gestaoIAWpp.produto.VarianteResumo;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = SimuladorController.class, properties = "simulador.phone-number-id=simulador-loja-demo")
class SimuladorControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean AtendimentoService atendimento;
    @MockitoBean NumeroWhatsappService numeros;
    @MockitoBean AgenteAtendimento agente;
    @MockitoBean CarrinhoService carrinho;
    @MockitoBean PedidoService pedidos;
    @MockitoBean ProdutoService produtos;
    @MockitoBean ClienteService clientes;
    @MockitoBean ConhecimentoService conhecimento;
    @MockitoBean ConversaService conversas;

    @Test
    @DisplayName("Telefone formatado vira só dígitos e o user_id leva o prefixo BR.SIM")
    void postMensagemRetornaTextoEIteracoes() throws Exception {
        var iteracao = new IteracaoTurnoResponse(1, "tool_use", 10, 5, 7, 3,
                List.of(new ToolPedidaResponse("consultar_produto", "{}")), null);
        when(atendimento.processarMensagem("simulador-loja-demo", "BR.SIM5511999990000", "5511999990000", "oi"))
                .thenReturn(new AgenteResponse("olá", List.of(iteracao), false));
        mvc.perform(post("/api/simulador/mensagens").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"telefone\":\"+55 (11) 99999-0000\",\"texto\":\"oi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texto").value("olá"))
                .andExpect(jsonPath("$.iteracoes[0].finishReason").value("tool_use"))
                .andExpect(jsonPath("$.iteracoes[0].tokensCacheLido").value(7))
                .andExpect(jsonPath("$.iteracoes[0].tokensCacheGravado").value(3))
                .andExpect(jsonPath("$.iteracoes[0].toolsPedidas[0].nome").value("consultar_produto"))
                .andExpect(jsonPath("$.chamadas").doesNotExist());
    }

    @Test
    @DisplayName("Telefone com dígitos fora de 10 a 15 retorna 400 sem chamar o atendimento")
    void deveRetornar400_quandoTelefoneInvalido() throws Exception {
        mvc.perform(post("/api/simulador/mensagens").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"telefone\":\"123\",\"texto\":\"oi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro")
                        .value("Telefone inválido: use só números com DDI, ex.: 5511999990000."));
        verify(atendimento, never()).processarMensagem(anyString(), anyString(), any(), anyString());
    }

    @Test
    void deveRetornar400_quandoTelefoneEmBranco() throws Exception {
        when(atendimento.processarMensagem(anyString(), any(), any(), anyString()))
                .thenThrow(new IllegalArgumentException("Telefone e texto são obrigatórios."));
        mvc.perform(post("/api/simulador/mensagens").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"telefone\":\" \",\"texto\":\"oi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Telefone e texto são obrigatórios."));
    }

    @Test
    @DisplayName("Número não cadastrado retorna 400 com a mensagem da exceção")
    void deveRetornar400_quandoNumeroNaoCadastrado() throws Exception {
        when(atendimento.processarMensagem(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new NumeroNaoCadastradoException());
        mvc.perform(post("/api/simulador/mensagens").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"telefone\":\"5511999990000\",\"texto\":\"oi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Número de atendimento não cadastrado."));
    }

    @Test
    @DisplayName("Estado lista as variantes da empresa com o nome completo e o carrinho do cliente")
    void getEstadoRetornaCarrinhoEEstoque() throws Exception {
        UUID empresa = UUID.randomUUID();
        UUID clienteId = UUID.randomUUID();
        UUID varianteId = UUID.randomUUID();
        ClienteResumo cliente = new ClienteResumo(clienteId, "BR.SIM5511999990000", "5511999990000", null, null);
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(clientes.buscar(empresa, "BR.SIM5511999990000")).thenReturn(Optional.of(cliente));
        var item = new ItemCarrinhoResumo(varianteId, "Camisa Básica (Preta / M)", new BigDecimal("49.90"), 2, true);
        when(carrinho.ver(empresa, clienteId)).thenReturn(new CarrinhoResumo(List.of(item), new BigDecimal("99.80")));
        when(produtos.listarVariantes(empresa)).thenReturn(List.of(new VarianteResumo(varianteId,
                "Camisa Básica (Preta / M)", "Cor: Preta, Tamanho: M", new BigDecimal("49.90"), true, 12, true)));
        mvc.perform(get("/api/simulador/estado").param("telefone", "5511999990000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carrinho.total").value(99.80))
                .andExpect(jsonPath("$.carrinho.itens[0].nome").value("Camisa Básica (Preta / M)"))
                .andExpect(jsonPath("$.carrinho.itens[0].precoUnitario").value(49.90))
                .andExpect(jsonPath("$.carrinho.itens[0].quantidade").value(2))
                .andExpect(jsonPath("$.carrinho.itens[0].subtotal").value(99.80))
                .andExpect(jsonPath("$.estoque.length()").value(1))
                .andExpect(jsonPath("$.estoque[0].varianteId").value(varianteId.toString()))
                .andExpect(jsonPath("$.estoque[0].nome").value("Camisa Básica (Preta / M)"))
                .andExpect(jsonPath("$.estoque[0].preco").value(49.90))
                .andExpect(jsonPath("$.estoque[0].quantidade").value(12));
    }

    @Test
    void getEstadoRetornaCarrinhoVazio_quandoClienteNaoExiste() throws Exception {
        UUID empresa = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(clientes.buscar(empresa, "BR.SIM5511999990000")).thenReturn(Optional.empty());
        mvc.perform(get("/api/simulador/estado").param("telefone", "5511999990000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carrinho.total").value(0))
                .andExpect(jsonPath("$.carrinho.itens.length()").value(0));
        verify(carrinho, never()).ver(any(), any());
    }

    @Test
    void userIdDoSimulador_cobreLimitesEEmBranco() {
        assertNull(SimuladorController.userIdDoSimulador(null));
        assertNull(SimuladorController.userIdDoSimulador("  "));
        assertEquals("BR.SIM1234567890", SimuladorController.userIdDoSimulador("1234567890"));
        assertEquals("BR.SIM123456789012345", SimuladorController.userIdDoSimulador("123456789012345"));
        assertThrows(IllegalArgumentException.class, () -> SimuladorController.userIdDoSimulador("123456789"));
        assertThrows(IllegalArgumentException.class, () -> SimuladorController.userIdDoSimulador("1234567890123456"));
    }

    @Test
    @DisplayName("T43 reset limpa o agente, as conversas, os pedidos e depois os carrinhos da empresa da demo e devolve 204")
    void resetReiniciaConversasECarrinhosDaEmpresaERetorna204() throws Exception {
        UUID empresa = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        mvc.perform(post("/api/simulador/reset")).andExpect(status().isNoContent());
        verify(agente).reiniciarConversas();
        verify(carrinho).reiniciarDemo(empresa);
        InOrder ordem = inOrder(agente, conversas, pedidos, carrinho);
        ordem.verify(agente).reiniciarConversas();
        ordem.verify(conversas).reiniciarDemo(empresa);
        ordem.verify(pedidos).reiniciarDemo(empresa);
        ordem.verify(carrinho).reiniciarDemo(empresa);
    }

    @Test
    void estadoSemTelefoneRetorna400() throws Exception {
        mvc.perform(get("/api/simulador/estado"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Requisição inválida."));
    }

    @Test
    @DisplayName("Estado com telefone em branco retorna 400 sem consultar a empresa")
    void deveRetornar400ComMensagemDoTelefone_quandoEstadoComTelefoneEmBranco() throws Exception {
        mvc.perform(get("/api/simulador/estado").param("telefone", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Telefone é obrigatório."));
        verify(numeros, never()).empresaDoNumero(anyString());
    }

    @Test
    @DisplayName("T35 memória de telefone sem cliente: notas nulas e zeros, sem criar cliente")
    void deveDevolverMemoriaVazia_quandoTelefoneSemCliente() throws Exception {
        UUID empresa = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(clientes.buscar(empresa, "BR.SIM5511999990000")).thenReturn(Optional.empty());

        mvc.perform(get("/api/simulador/memoria").param("telefone", "+55 11 99999-0000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notas").value(nullValue()))
                .andExpect(jsonPath("$.turnosLiterais").value(0))
                .andExpect(jsonPath("$.tokensExtracao.entrada").value(0))
                .andExpect(jsonPath("$.tokensExtracao.saida").value(0));

        verify(clientes, never()).identificar(any(), any(), any());
        verifyNoInteractions(agente);
    }

    @Test
    @DisplayName("Memória de um cliente vem do agente, pelo id resolvido pelo telefone")
    void deveDevolverAMemoriaDoAgente_quandoTelefoneTemCliente() throws Exception {
        UUID empresa = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(clientes.buscar(empresa, "BR.SIM5511999990000")).thenReturn(Optional.of(
                new ClienteResumo(cliente, "BR.SIM5511999990000", "5511999990000", null, null)));
        when(agente.verMemoria(cliente))
                .thenReturn(new MemoriaResponse(null, 3, new MemoriaResponse.TokensExtracao(0, 0)));

        mvc.perform(get("/api/simulador/memoria").param("telefone", "5511999990000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turnosLiterais").value(3));
    }

    @Test
    @DisplayName("T34 memória compactada mostra as notas, os turnos literais e os tokens da extração")
    void deveDevolverNotasETokens_quandoMemoriaFoiCompactada() throws Exception {
        UUID empresa = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(clientes.buscar(empresa, "BR.SIM5511999990000")).thenReturn(Optional.of(
                new ClienteResumo(cliente, "BR.SIM5511999990000", "5511999990000", null, null)));
        var notas = new Notas("camisa M", List.of("polo azul, cara"), "Entrega em casa", "Pix",
                List.of("Rua X, 10"), null);
        when(agente.verMemoria(cliente))
                .thenReturn(new MemoriaResponse(notas, 3, new MemoriaResponse.TokensExtracao(120, 30)));

        mvc.perform(get("/api/simulador/memoria").param("telefone", "5511999990000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notas.procura").value("camisa M"))
                .andExpect(jsonPath("$.notas.descartados[0]").value("polo azul, cara"))
                .andExpect(jsonPath("$.notas.formaEntrega").value("Entrega em casa"))
                .andExpect(jsonPath("$.notas.formaPagamento").value("Pix"))
                .andExpect(jsonPath("$.notas.endereco[0]").value("Rua X, 10"))
                .andExpect(jsonPath("$.turnosLiterais").value(3))
                .andExpect(jsonPath("$.tokensExtracao.entrada").value(120))
                .andExpect(jsonPath("$.tokensExtracao.saida").value(30));
    }

    @ParameterizedTest
    @MethodSource("telefonesInvalidosDaMemoria")
    @DisplayName("T36 memória com telefone ausente ou inválido retorna 400")
    void deveRetornar400_quandoMemoriaSemTelefoneValido(String telefone, String mensagem) throws Exception {
        var requisicao = get("/api/simulador/memoria");
        if (telefone != null) {
            requisicao.param("telefone", telefone);
        }

        mvc.perform(requisicao)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value(mensagem));
        verify(numeros, never()).empresaDoNumero(anyString());
    }

    static Stream<Arguments> telefonesInvalidosDaMemoria() {
        return Stream.of(
                Arguments.of(null, "Requisição inválida."),
                Arguments.of(" ", "Telefone é obrigatório."),
                Arguments.of("123", "Telefone inválido: use só números com DDI, ex.: 5511999990000."));
    }

    @Test
    void jsonMalformadoRetorna400() throws Exception {
        mvc.perform(post("/api/simulador/mensagens").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Requisição inválida."));
    }

    @Test
    @DisplayName("Arquivo enviado por multipart devolve o texto preparado sem aviso")
    void deveRetornar200ComTextoEAviso_quandoArquivoEnviadoPorMultipart() throws Exception {
        byte[] bytes = "%PDF-conteudo".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(conhecimento.prepararArquivo(new ArquivoEnviado(bytes))).thenReturn(new TextoPreparado("# Trocas", null));
        mvc.perform(multipart("/api/simulador/conhecimento/extracoes")
                        .file(new MockMultipartFile("arquivo", "a.pdf", "application/pdf", bytes)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texto").value("# Trocas"))
                .andExpect(jsonPath("$.aviso").doesNotExist());
    }

    @Test
    @DisplayName("Texto enviado por JSON devolve o texto preparado com o aviso do serviço")
    void deveRetornar200ComAviso_quandoTextoEnviadoPorJson() throws Exception {
        String aviso = "Não consegui organizar o texto em seções. Revise antes de cadastrar.";
        when(conhecimento.prepararTexto("Prazo de 7 dias")).thenReturn(new TextoPreparado("Prazo de 7 dias", aviso));
        mvc.perform(post("/api/simulador/conhecimento/extracoes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"Prazo de 7 dias\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texto").value("Prazo de 7 dias"))
                .andExpect(jsonPath("$.aviso").value(aviso));
    }

    @Test
    void deveRetornar400ComRequisicaoInvalida_quandoMultipartSemParteArquivo() throws Exception {
        mvc.perform(multipart("/api/simulador/conhecimento/extracoes"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Requisição inválida."));
        verify(conhecimento, never()).prepararArquivo(any());
    }

    @Test
    @DisplayName("Cadastrar documento devolve 201 com o resumo, usando a empresa do número do simulador")
    void deveRetornar201ComODocumento_quandoCadastra() throws Exception {
        UUID empresa = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(conhecimento.cadastrar(empresa, new NovoDocumento("Trocas", "# Prazo\n7 dias", OrigemDocumento.TEXTO)))
                .thenReturn(new DocumentoResumo(id, "Trocas", OrigemDocumento.TEXTO, Instant.parse("2026-12-06T10:00:00Z")));
        mvc.perform(post("/api/simulador/conhecimento/documentos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titulo\":\"Trocas\",\"texto\":\"# Prazo\\n7 dias\",\"origem\":\"TEXTO\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.titulo").value("Trocas"))
                .andExpect(jsonPath("$.origem").value("TEXTO"))
                .andExpect(jsonPath("$.criadoEm").exists());
    }

    @Test
    @DisplayName("Listar documentos devolve 200 com os documentos da empresa")
    void deveRetornar200ComAListaDaEmpresa_quandoLista() throws Exception {
        UUID empresa = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        when(conhecimento.listar(empresa)).thenReturn(List.of(
                new DocumentoResumo(UUID.randomUUID(), "Trocas", OrigemDocumento.TEXTO, Instant.parse("2026-12-06T10:00:00Z")),
                new DocumentoResumo(UUID.randomUUID(), "Frete", OrigemDocumento.PDF, Instant.parse("2026-12-06T11:00:00Z"))));
        mvc.perform(get("/api/simulador/conhecimento/documentos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].titulo").value("Trocas"));
    }

    @Test
    @DisplayName("Apagar documento devolve 204 e apaga só da empresa do número do simulador")
    void deveRetornar204EApagarDaEmpresa_quandoApaga() throws Exception {
        UUID empresa = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        when(numeros.empresaDoNumero("simulador-loja-demo")).thenReturn(empresa);
        mvc.perform(delete("/api/simulador/conhecimento/documentos/{id}", id))
                .andExpect(status().isNoContent());
        verify(conhecimento).apagar(empresa, id);
    }

    static Stream<Arguments> errosDeNegocioDaBase() {
        return Stream.of(
                Arguments.of(new DocumentoInvalidoException("O texto está vazio."), 400),
                Arguments.of(new DocumentoNaoEncontradoException(), 404),
                Arguments.of(new ArquivoGrandeDemaisException(), 413),
                Arguments.of(new TipoArquivoNaoSuportadoException(), 415),
                Arguments.of(new DocumentoNaoLidoException(), 422));
    }

    @ParameterizedTest
    @MethodSource("errosDeNegocioDaBase")
    @DisplayName("Cada erro de negócio da base vira o status da RN20 com a mensagem da exceção")
    void deveRetornarStatusECorpoDeErro_quandoServicoLancaErroDeNegocio(RuntimeException erro, int status)
            throws Exception {
        when(conhecimento.prepararTexto(any())).thenThrow(erro);
        mvc.perform(post("/api/simulador/conhecimento/extracoes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"x\"}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.erro").value(erro.getMessage()));
    }

    static Stream<RuntimeException> falhasTecnicasDaBase() {
        return Stream.of(
                new ServicoExternoIndisponivelException(new RuntimeException("detalhe interno")),
                new FalhaEmbeddingException("Voyage respondeu HTTP 401"));
    }

    @ParameterizedTest
    @MethodSource("falhasTecnicasDaBase")
    @DisplayName("Falha técnica vira 503 com mensagem fixa, sem vazar o detalhe")
    void deveRetornar503ComMensagemFixa_quandoFalhaTecnica(RuntimeException falha) throws Exception {
        when(conhecimento.prepararTexto(any())).thenThrow(falha);
        mvc.perform(post("/api/simulador/conhecimento/extracoes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"x\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.erro").value("Serviço indisponível no momento. Tente de novo."))
                .andExpect(content().string(not(containsString("detalhe interno"))))
                .andExpect(content().string(not(containsString("401"))));
    }
}
