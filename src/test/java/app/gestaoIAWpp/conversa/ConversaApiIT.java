package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP do quadro, do detalhe e dos chamados abertos (T01 a T12, T40): aplicação inteira, SQL real e PostgreSQL
 * via Testcontainers. O relógio é fixo, então "24 horas atrás" é determinístico. O MockMvc roda na thread do teste:
 * o JDBC do teste e o controller enxergam os mesmos dados e tudo reverte no fim ({@code @Transactional}). O banco é
 * compartilhado, então cada teste localiza o seu cartão pelo id da conversa e não conta as linhas da coluna.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ConversaApiIT {

    private static final Instant INSTANTE_FIXO = Instant.parse("2026-12-16T12:00:00Z");
    private static final OffsetDateTime AGORA = OffsetDateTime.ofInstant(INSTANTE_FIXO, ZoneOffset.UTC);

    @TestConfiguration
    static class RelogioFixo {
        @Bean
        Clock relogioFixo() {
            return Clock.fixed(INSTANTE_FIXO, ZoneOffset.UTC);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ConversaService conversas;

    @Autowired
    EntityManager em;

    private BancoDeConversa banco;
    private UUID loja;
    private Statistics estatisticas;

    @BeforeEach
    void prepararBanco() {
        estatisticas = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        banco = new BancoDeConversa(jdbc);
        loja = banco.lojaDemo();
    }

    private UUID conversa(String estado, OffsetDateTime ultimaMensagemDoCliente) {
        return banco.conversa(loja, banco.cliente(loja), estado, ultimaMensagemDoCliente);
    }

    private String quadro() throws Exception {
        return mvc.perform(get("/api/conversas")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> idsDaColuna(String quadro, String coluna) {
        return JsonPath.read(quadro, "$." + coluna + "[*].conversaId");
    }

    private static Map<String, Object> cartao(String quadro, String coluna, UUID conversaId) {
        List<Map<String, Object>> achados = JsonPath.read(quadro,
                "$." + coluna + "[?(@.conversaId=='" + conversaId + "')]");
        assertThat(achados).hasSize(1);
        return achados.get(0);
    }

    @Test
    @DisplayName("T01 cada conversa aparece na coluna do seu estado e a encerrada não aparece em nenhuma")
    void deveColocarCadaConversaNaSuaColuna_quandoHaUmaPorEstado() throws Exception {
        UUID aguardando = conversa("AGUARDANDO_HUMANO", null);
        UUID humano = conversa("HUMANO", null);
        UUID bot = conversa("BOT", AGORA.minusHours(1));
        UUID encerrada = conversa("ENCERRADA", AGORA.minusHours(1));

        String corpo = quadro();

        assertThat(cartao(corpo, "aguardandoHumano", aguardando)).containsEntry("estado", "AGUARDANDO_HUMANO");
        assertThat(cartao(corpo, "humano", humano)).containsEntry("estado", "HUMANO");
        assertThat(cartao(corpo, "bot", bot)).containsEntry("estado", "BOT");
        assertThat(Stream.of("aguardandoHumano", "humano", "bot").flatMap(c -> idsDaColuna(corpo, c).stream()))
                .doesNotContain(encerrada.toString());
    }

    @Test
    @DisplayName("T02 conversa em BOT com a última mensagem do cliente há exatas 24h aparece")
    void deveMostrarConversaBot_quandoUltimaMensagemDoClienteHaExatas24Horas() throws Exception {
        UUID noLimite = conversa("BOT", AGORA.minusHours(24));

        assertThat(idsDaColuna(quadro(), "bot")).contains(noLimite.toString());
    }

    @Test
    @DisplayName("T02 conversa em BOT com a última mensagem do cliente há 24h e 1 minuto não aparece")
    void deveOmitirConversaBot_quandoUltimaMensagemDoClienteHa24HorasE1Minuto() throws Exception {
        UUID passouDoLimite = conversa("BOT", AGORA.minusHours(24).minusMinutes(1));

        assertThat(idsDaColuna(quadro(), "bot")).doesNotContain(passouDoLimite.toString());
    }

    @Test
    @DisplayName("T03 aguardando humano e humano aparecem mesmo com a última mensagem há 3 dias")
    void deveMostrarAguardandoHumanoEHumano_quandoUltimaMensagemHa3Dias() throws Exception {
        UUID aguardando = conversa("AGUARDANDO_HUMANO", AGORA.minusDays(3));
        UUID humano = conversa("HUMANO", AGORA.minusDays(3));

        String corpo = quadro();

        assertThat(idsDaColuna(corpo, "aguardandoHumano")).contains(aguardando.toString());
        assertThat(idsDaColuna(corpo, "humano")).contains(humano.toString());
    }

    @Test
    @DisplayName("T04 aguardando humano: a mensagem mais recente primeiro, mesmo com o chamado mais antigo")
    void deveOrdenarPelaMensagemMaisRecente_quandoDoisAguardandoHumano() throws Exception {
        UUID chamadoAntigo = conversa("AGUARDANDO_HUMANO", null);
        UUID chamadoNovo = conversa("AGUARDANDO_HUMANO", null);
        banco.chamado(loja, chamadoAntigo, null, "ABERTO", AGORA.minusHours(3));
        banco.chamado(loja, chamadoNovo, null, "ABERTO", AGORA.minusHours(1));
        banco.mensagem(chamadoAntigo, "CLIENTE", "ainda aqui", AGORA.minusHours(2));
        banco.mensagem(chamadoNovo, "CLIENTE", "oi", AGORA.minusMinutes(1));

        List<String> ids = idsDaColuna(quadro(), "aguardandoHumano");

        assertThat(ids).contains(chamadoAntigo.toString(), chamadoNovo.toString());
        assertThat(ids.indexOf(chamadoNovo.toString())).isLessThan(ids.indexOf(chamadoAntigo.toString()));
    }

    @Test
    @DisplayName("T05 bot: a conversa com a mensagem mais recente vem primeiro")
    void deveOrdenarPelaMensagemMaisRecente_quandoDuasConversasEmBot() throws Exception {
        UUID menosRecente = conversa("BOT", AGORA.minusHours(2));
        UUID maisRecente = conversa("BOT", AGORA.minusHours(2));
        banco.mensagem(menosRecente, "CLIENTE", "antiga", AGORA.minusHours(3));
        banco.mensagem(maisRecente, "CLIENTE", "nova", AGORA.minusHours(1));

        List<String> ids = idsDaColuna(quadro(), "bot");

        assertThat(ids).contains(menosRecente.toString(), maisRecente.toString());
        assertThat(ids.indexOf(maisRecente.toString())).isLessThan(ids.indexOf(menosRecente.toString()));
    }

    static Stream<Arguments> nomesDeExibicao() {
        return Stream.of(
                Arguments.of("Ana Souza", "Ana WA", "5511999990001", "Ana Souza"),
                Arguments.of(null, "Ana WA", "5511999990002", "Ana WA"),
                Arguments.of(null, null, "5511999990003", "5511999990003"));
    }

    @ParameterizedTest
    @MethodSource("nomesDeExibicao")
    @DisplayName("T06 o nome do cartão é o nome, depois o nome do perfil, depois o telefone")
    void deveMostrarNomeDepoisPerfilDepoisTelefone_quandoClienteTemCadaUmDosDados(String nome, String nomePerfil,
            String telefone, String esperado) throws Exception {
        UUID cliente = banco.cliente(loja, nome, nomePerfil, telefone);
        UUID conversa = banco.conversa(loja, cliente, "HUMANO", null);

        Map<String, Object> cartao = cartao(quadro(), "humano", conversa);

        assertThat(cartao).containsEntry("nome", esperado).containsEntry("telefone", telefone);
    }

    @Test
    @DisplayName("T07 a última mensagem do cartão é a mais recente, de qualquer autor")
    void deveMostrarTextoEAutorDoBot_quandoAUltimaMensagemEDoBot() throws Exception {
        UUID conversa = conversa("HUMANO", null);
        banco.mensagem(conversa, "CLIENTE", "quero trocar", AGORA.minusMinutes(10));
        banco.mensagem(conversa, "BOT", "claro, vou chamar alguém", AGORA.minusMinutes(9));

        Map<String, Object> cartao = cartao(quadro(), "humano", conversa);

        Map<?, ?> ultima = (Map<?, ?>) cartao.get("ultimaMensagem");
        assertThat(ultima.get("texto")).isEqualTo("claro, vou chamar alguém");
        assertThat(ultima.get("autor")).isEqualTo("BOT");
        assertThat(ultima.get("criadoEm")).isNotNull();
    }

    @Test
    @DisplayName("T07 conversa sem mensagem tem a última mensagem nula")
    void deveTerUltimaMensagemNula_quandoConversaNaoTemMensagem() throws Exception {
        UUID semMensagem = conversa("HUMANO", null);

        Map<String, Object> cartao = cartao(quadro(), "humano", semMensagem);

        assertThat(cartao).containsKey("ultimaMensagem");
        assertThat(cartao.get("ultimaMensagem")).isNull();
    }

    @Test
    @DisplayName("T09 o pedidoId do cartão é o do chamado mais recente da conversa")
    void deveMostrarPedidoDoChamadoMaisRecente_quandoConversaTemDoisChamados() throws Exception {
        UUID conversa = conversa("AGUARDANDO_HUMANO", null);
        UUID pedidoAntigo = banco.pedido(loja, banco.cliente(loja));
        UUID pedidoRecente = banco.pedido(loja, banco.cliente(loja));
        banco.chamado(loja, conversa, pedidoAntigo, "ATENDIDO", AGORA.minusDays(5));
        banco.chamado(loja, conversa, pedidoRecente, "ABERTO", AGORA.minusHours(1));

        Map<String, Object> cartao = cartao(quadro(), "aguardandoHumano", conversa);

        assertThat(cartao).containsEntry("pedidoId", pedidoRecente.toString());
    }

    @Test
    @DisplayName("T09 o pedidoId do cartão é nulo quando o chamado não tem pedido")
    void deveTerPedidoNulo_quandoChamadoNaoTemPedido() throws Exception {
        UUID conversa = conversa("AGUARDANDO_HUMANO", null);
        banco.chamado(loja, conversa, null, "ABERTO", AGORA.minusHours(1));

        Map<String, Object> cartao = cartao(quadro(), "aguardandoHumano", conversa);

        assertThat(cartao).containsKey("pedidoId");
        assertThat(cartao.get("pedidoId")).isNull();
    }

    @Test
    @DisplayName("RN02 detalhe em aguardando humano: só os 5 campos, motivos em ordem, data e pedido do chamado")
    void deveDetalharSoChamadoEPedido_quandoConversaAguardaHumano() throws Exception {
        UUID cliente = banco.cliente(loja, "Ana Souza", null, "5511999990004");
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", AGORA.minusMinutes(40));
        UUID pedido = banco.pedido(loja, cliente);
        UUID chamado = banco.chamado(loja, conversa, pedido, "ABERTO", AGORA.minusMinutes(30));
        banco.motivo(chamado, 0, "PEDIDO_FINALIZADO");
        banco.motivo(chamado, 1, "CLIENTE_PEDIU");
        banco.mensagem(conversa, "CLIENTE", "quero finalizar", AGORA.minusMinutes(40));

        String corpo = mvc.perform(get("/api/conversas/{conversaId}", conversa))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversaId").value(conversa.toString()))
                .andExpect(jsonPath("$.estado").value("AGUARDANDO_HUMANO"))
                .andExpect(jsonPath("$.pedidoId").value(pedido.toString()))
                .andExpect(jsonPath("$.motivos").value(contains("PEDIDO_FINALIZADO", "CLIENTE_PEDIU")))
                .andExpect(jsonPath("$.length()").value(5))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(OffsetDateTime.parse(JsonPath.<String>read(corpo, "$.chamadoCriadoEm")).toInstant())
                .isEqualTo(AGORA.minusMinutes(30).toInstant());
    }

    @Test
    @DisplayName("RN02 detalhe em BOT sem chamado: motivos vazios, data do chamado e pedido nulos")
    void deveDetalharSemChamado_quandoConversaEstaEmBot() throws Exception {
        UUID conversa = conversa("BOT", AGORA.minusMinutes(5));

        mvc.perform(get("/api/conversas/{conversaId}", conversa))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("BOT"))
                .andExpect(jsonPath("$.motivos").isEmpty())
                .andExpect(jsonPath("$.chamadoCriadoEm").isEmpty())
                .andExpect(jsonPath("$.pedidoId").isEmpty());
    }

    @Test
    @DisplayName("RN02 detalhe com chamado atendido e outro aberto mais recente usa o mais recente")
    void deveUsarChamadoMaisRecente_quandoHaAtendidoEAberto() throws Exception {
        UUID cliente = banco.cliente(loja);
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", AGORA.minusMinutes(40));
        UUID antigo = banco.chamado(loja, conversa, null, "ATENDIDO", AGORA.minusDays(2));
        banco.motivo(antigo, 0, "FALHA_TECNICA");
        UUID recente = banco.chamado(loja, conversa, null, "ABERTO", AGORA.minusMinutes(30));
        banco.motivo(recente, 0, "CLIENTE_PEDIU");

        mvc.perform(get("/api/conversas/{conversaId}", conversa))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motivos").value(contains("CLIENTE_PEDIU")));
    }

    @Test
    @DisplayName("RN02 o detalhe faz no máximo 2 consultas: a conversa e o chamado mais recente com os motivos")
    void deveFazerDuasConsultas_quandoDetalheTemChamadoComMotivos() {
        UUID cliente = banco.cliente(loja);
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", AGORA.minusMinutes(40));
        UUID chamado = banco.chamado(loja, conversa, null, "ABERTO", AGORA.minusMinutes(30));
        banco.motivo(chamado, 0, "PEDIDO_FINALIZADO");
        banco.motivo(chamado, 1, "CLIENTE_PEDIU");
        em.clear();
        estatisticas.clear();

        ConversaDetalhe detalhe = conversas.detalhe(loja, conversa).orElseThrow();

        assertThat(detalhe.motivos()).containsExactly(MotivoChamado.PEDIDO_FINALIZADO, MotivoChamado.CLIENTE_PEDIU);
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("RN02 conversa de outra empresa responde 404 com erro fixo, igual à inexistente")
    void deveResponder404_quandoConversaEDeOutraEmpresa() throws Exception {
        UUID outra = banco.empresa(BancoDeConversa.DOCUMENTO_OUTRA_EMPRESA);
        UUID conversaDeOutra = banco.conversa(outra, banco.cliente(outra));

        mvc.perform(get("/api/conversas/{conversaId}", conversaDeOutra))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Conversa não encontrada."));
    }

    @Test
    @DisplayName("T12 id que não é UUID responde 400 com erro fixo")
    void deveResponder400_quandoIdDaConversaEMalformado() throws Exception {
        mvc.perform(get("/api/conversas/{conversaId}", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }

    @Test
    @DisplayName("T40 lista só os chamados abertos da empresa atual, com motivos, cliente e pedido")
    void deveListarSoChamadosAbertosDaEmpresaAtual_quandoHaChamadoDeOutraEmpresa() throws Exception {
        UUID clienteDemo = banco.cliente(loja);
        UUID pedidoDemo = banco.pedido(loja, clienteDemo);
        UUID outra = banco.empresa(BancoDeConversa.DOCUMENTO_OUTRA_EMPRESA);
        UUID clienteOutra = banco.cliente(outra);
        conversas.chamarAtendente(loja, clienteDemo, MotivoChamado.PEDIDO_FINALIZADO, pedidoDemo);
        conversas.chamarAtendente(outra, clienteOutra, MotivoChamado.CLIENTE_PEDIU, null);

        String corpo = mvc.perform(get("/api/chamados")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        List<String> clientes = JsonPath.read(corpo, "$[*].clienteId");
        assertThat(clientes).contains(clienteDemo.toString()).doesNotContain(clienteOutra.toString());
        assertThat(JsonPath.<List<String>>read(corpo, "$[?(@.clienteId=='" + clienteDemo + "')].pedidoId"))
                .containsExactly(pedidoDemo.toString());
        assertThat(JsonPath.<List<List<String>>>read(corpo, "$[?(@.clienteId=='" + clienteDemo + "')].motivos"))
                .containsExactly(List.of("PEDIDO_FINALIZADO"));
    }

    private String estadoDaConversa(UUID conversa) {
        return jdbc.queryForObject("SELECT estado FROM conversa WHERE id = ?", String.class, conversa);
    }

    private String statusDoChamado(UUID chamado) {
        return jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, chamado);
    }

    @Test
    @DisplayName("T14 assumir move a conversa para HUMANO, atende o chamado e o cartão passa à coluna humano com o pedido")
    void deveAssumirEMoverParaHumano_quandoConversaAguardaHumano() throws Exception {
        UUID cliente = banco.cliente(loja);
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", null);
        UUID pedido = banco.pedido(loja, cliente);
        UUID chamado = banco.chamado(loja, conversa, pedido, "ABERTO", AGORA.minusMinutes(30));

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversa))
                .andExpect(status().isNoContent());

        assertThat(estadoDaConversa(conversa)).isEqualTo("HUMANO");
        assertThat(statusDoChamado(chamado)).isEqualTo("ATENDIDO");
        String corpo = quadro();
        assertThat(idsDaColuna(corpo, "aguardandoHumano")).doesNotContain(conversa.toString());
        assertThat(cartao(corpo, "humano", conversa)).containsEntry("pedidoId", pedido.toString());
    }

    @Test
    @DisplayName("T15 assumir conversa que já está em HUMANO responde 409 e não altera conversa nem chamado")
    void deveResponder409SemAlterarNada_quandoConversaJaEstaEmHumano() throws Exception {
        UUID conversa = conversa("HUMANO", null);
        UUID chamado = banco.chamado(loja, conversa, null, "ATENDIDO", AGORA.minusMinutes(30));

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversa))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Esta conversa não está aguardando atendente"));

        assertThat(estadoDaConversa(conversa)).isEqualTo("HUMANO");
        assertThat(statusDoChamado(chamado)).isEqualTo("ATENDIDO");
    }

    @Test
    @DisplayName("T15 assumir conversa de outra empresa responde 404 e não altera a conversa")
    void deveResponder404_quandoAssumirConversaDeOutraEmpresa() throws Exception {
        UUID outra = banco.empresa(BancoDeConversa.DOCUMENTO_OUTRA_EMPRESA);
        UUID conversaDeOutra = banco.conversa(outra, banco.cliente(outra), "AGUARDANDO_HUMANO", null);

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversaDeOutra))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Conversa não encontrada."));

        assertThat(estadoDaConversa(conversaDeOutra)).isEqualTo("AGUARDANDO_HUMANO");
    }
}
