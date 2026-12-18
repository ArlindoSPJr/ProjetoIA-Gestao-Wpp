package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP de {@code GET /api/pedidos} e {@code GET /api/pedidos/{id}} (RN04b, RN12, RN13, CA20; aba Pedidos RN01-RN03): aplicação inteira, SQL real e PostgreSQL via
 * Testcontainers. O MockMvc roda na thread do teste, então o JDBC do teste e o controller enxergam os mesmos dados e
 * tudo reverte no fim ({@code @Transactional}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class PedidoApiIT {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID outraEmpresa() {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Outra LTDA', 'Outra', ?) RETURNING id
                """, UUID.class, DOCUMENTO_OUTRA_EMPRESA);
    }

    /** Pedido AGUARDANDO_VALIDACAO com cliente, carrinho e formas próprias da empresa; o numero é explícito. */
    private UUID pedido(UUID empresa, int numero, String entrega, String pagamento) {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        UUID formaEntrega = jdbc.queryForObject(
                "INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, ?, false) RETURNING id",
                UUID.class, empresa, entrega);
        UUID formaPagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, pagamento);
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', ?) RETURNING id
                """, UUID.class, empresa, cliente, carrinho, formaEntrega, formaPagamento, numero);
    }

    @Test
    @DisplayName("Detalhe: devolve 200 com número, status e formas quando o pedido é da empresa atual")
    void deveDevolverOPedido_quandoPedidoDaEmpresa() throws Exception {
        UUID daLoja = pedido(lojaDemo(), 7001, "Retirada IT", "Pix IT");

        mvc.perform(get("/api/pedidos/{id}", daLoja))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(daLoja.toString()))
                .andExpect(jsonPath("$.numero").value(7001))
                .andExpect(jsonPath("$.status").value("AGUARDANDO_VALIDACAO"))
                .andExpect(jsonPath("$.formaEntrega").value("Retirada IT"))
                .andExpect(jsonPath("$.formaPagamento").value("Pix IT"))
                .andExpect(jsonPath("$", hasKey("endereco")))
                .andExpect(jsonPath("$.endereco").value(nullValue()));
    }

    @Test
    @DisplayName("Detalhe: responde 404 com erro fixo quando o pedido é de outra empresa")
    void deveResponder404ComErro_quandoPedidoDeOutraEmpresa() throws Exception {
        UUID deOutra = pedido(outraEmpresa(), 7002, "Entrega Outra", "Cartão Outra");

        mvc.perform(get("/api/pedidos/{id}", deOutra))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
    }

    @Test
    @DisplayName("Detalhe: responde 404 com o mesmo erro quando o id não existe")
    void deveResponder404ComErro_quandoIdInexistente() throws Exception {
        mvc.perform(get("/api/pedidos/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
    }

    @Test
    @DisplayName("Detalhe: responde 400 com erro fixo, sem ecoar a entrada, quando o id é malformado")
    void deveResponder400ComErro_quandoIdMalformado() throws Exception {
        mvc.perform(get("/api/pedidos/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }

    /** As formas de entrega e de pagamento da empresa, criadas uma vez por teste (o nome é único por empresa). */
    private record Formas(UUID entrega, UUID pagamento) {
    }

    private Formas formas(UUID empresa, boolean exigeEndereco) {
        return new Formas(
                jdbc.queryForObject("""
                        INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, 'Entrega IT', ?)
                        RETURNING id
                        """, UUID.class, empresa, exigeEndereco),
                jdbc.queryForObject(
                        "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, 'Pix IT') RETURNING id",
                        UUID.class, empresa));
    }

    private UUID novoCliente(UUID empresa, String nome, String nomePerfil, String telefone) {
        return jdbc.queryForObject("""
                INSERT INTO cliente (empresa_id, user_id, nome, nome_perfil, telefone) VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, empresa, "u-" + UUID.randomUUID(), nome, nomePerfil, telefone);
    }

    /** Pedido com cliente e carrinho (um item da variante dada) próprios; {@code criadoEm} e {@code numero} explícitos. */
    private UUID pedidoEm(UUID empresa, Formas formas, int numero, Instant criadoEm, String status, UUID cliente,
            UUID variante, int quantidade) {
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'CONVERTIDO') RETURNING id",
                UUID.class, empresa, cliente);
        jdbc.update("INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, ?)", carrinho,
                variante, quantidade);
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero, criado_em)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, cliente, carrinho, formas.entrega(), formas.pagamento(), status, numero,
                Timestamp.from(criadoEm));
    }

    /** A Camisa Básica Preta/M do seed da Loja Demo (49,90). */
    private UUID pretaM() {
        return jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' AND v.quantidade_estoque = 12
                """, UUID.class);
    }

    /** 12 pedidos da loja: os numerados 1 a 12 em ordem de criação, menos o 5 e o 6, que têm o mesmo {@code criado_em}. */
    private void dozePedidosComEmpate() {
        UUID loja = lojaDemo();
        Formas formas = formas(loja, false);
        UUID variante = pretaM();
        for (int numero = 1; numero <= 12; numero++) {
            Instant criadoEm = BASE.plusSeconds(60L * (numero == 6 ? 5 : numero));
            pedidoEm(loja, formas, numero, criadoEm, "AGUARDANDO_VALIDACAO", novoCliente(loja, null, "p" + numero, "5511999990000"),
                    variante, 1);
        }
    }

    @Test
    @DisplayName("T31 página 0 traz 10 pedidos do mais novo ao mais antigo, desempata pelo número maior e conta 12")
    void deveListarDezDoMaisNovoAoMaisAntigoComDesempate_quandoPrimeiraPagina() throws Exception {
        dozePedidosComEmpate();

        mvc.perform(get("/api/pedidos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(0))
                .andExpect(jsonPath("$.totalPedidos").value(12))
                .andExpect(jsonPath("$.pedidos", hasSize(10)))
                .andExpect(jsonPath("$.pedidos[*].numero", contains(12, 11, 10, 9, 8, 7, 6, 5, 4, 3)));
    }

    @Test
    @DisplayName("T31 página 1 traz os 2 pedidos que sobram")
    void deveListarOsDoisQueSobram_quandoSegundaPagina() throws Exception {
        dozePedidosComEmpate();

        mvc.perform(get("/api/pedidos").param("pagina", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(1))
                .andExpect(jsonPath("$.totalPedidos").value(12))
                .andExpect(jsonPath("$.pedidos[*].numero", contains(2, 1)));
    }

    @Test
    @DisplayName("T32 página além do fim devolve lista vazia com o total")
    void deveDevolverListaVaziaComTotal_quandoPaginaAlemDoFim() throws Exception {
        dozePedidosComEmpate();

        mvc.perform(get("/api/pedidos").param("pagina", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pedidos", hasSize(0)))
                .andExpect(jsonPath("$.pagina").value(5))
                .andExpect(jsonPath("$.totalPedidos").value(12));
    }

    @Test
    @DisplayName("T32 página gigante, cujo offset estoura o int, também devolve lista vazia com o total")
    void deveDevolverListaVaziaComTotal_quandoPaginaGigante() throws Exception {
        dozePedidosComEmpate();

        mvc.perform(get("/api/pedidos").param("pagina", String.valueOf(Integer.MAX_VALUE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pedidos", hasSize(0)))
                .andExpect(jsonPath("$.totalPedidos").value(12));
    }

    @Test
    @DisplayName("T33 filtra por status e, sem status, traz todos, inclusive os cancelados")
    void deveFiltrarPorStatus_quandoStatusInformado() throws Exception {
        UUID loja = lojaDemo();
        Formas formas = formas(loja, false);
        UUID variante = pretaM();
        pedidoEm(loja, formas, 1, BASE, "CANCELADO", novoCliente(loja, "Ana", null, "5511999990000"), variante, 1);
        pedidoEm(loja, formas, 2, BASE.plusSeconds(60), "CONCLUIDO", novoCliente(loja, "Bia", null, "5511999990000"), variante, 1);
        pedidoEm(loja, formas, 3, BASE.plusSeconds(120), "CANCELADO", novoCliente(loja, "Cris", null, "5511999990000"), variante, 1);

        mvc.perform(get("/api/pedidos").param("status", "CANCELADO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPedidos").value(2))
                .andExpect(jsonPath("$.pedidos[*].numero", contains(3, 1)));
        mvc.perform(get("/api/pedidos").param("status", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPedidos").value(3));
    }

    @Test
    @DisplayName("T34 status fora do enum responde 400 com erro fixo")
    void deveResponder400_quandoStatusInvalido() throws Exception {
        mvc.perform(get("/api/pedidos").param("status", "EXPIRADO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Status inválido."));
    }

    @Test
    @DisplayName("T35 página negativa ou não numérica responde 400 com erro fixo")
    void deveResponder400_quandoPaginaNegativaOuNaoNumerica() throws Exception {
        mvc.perform(get("/api/pedidos").param("pagina", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Página inválida."));
        mvc.perform(get("/api/pedidos").param("pagina", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Página inválida."));
    }

    @Test
    @DisplayName("T36 a lista não traz pedido de outra empresa")
    void deveNaoListarPedidoDeOutraEmpresa_quandoExistemPedidosDasDuas() throws Exception {
        UUID loja = lojaDemo();
        UUID outra = outraEmpresa();
        UUID variante = pretaM();
        pedidoEm(loja, formas(loja, false), 1, BASE, "AGUARDANDO_VALIDACAO", novoCliente(loja, "Ana", null, "5511999990000"),
                variante, 1);
        pedidoEm(outra, formas(outra, false), 1, BASE, "AGUARDANDO_VALIDACAO", novoCliente(outra, "Zé", null, "5511999990000"),
                variante, 1);

        mvc.perform(get("/api/pedidos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPedidos").value(1))
                .andExpect(jsonPath("$.pedidos[0].cliente").value("Ana"));
    }

    @Test
    @DisplayName("T36 linha da lista traz cliente, soma das quantidades e total a preço atual")
    void deveTrazerClienteQuantidadeETotal_quandoPedidoSemTotalGravado() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, false), 7, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, null, "ana_s", "5511999990000"), pretaM(), 2);

        mvc.perform(get("/api/pedidos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pedidos[0].id").value(pedido.toString()))
                .andExpect(jsonPath("$.pedidos[0].numero").value(7))
                .andExpect(jsonPath("$.pedidos[0].cliente").value("ana_s"))
                .andExpect(jsonPath("$.pedidos[0].quantidadeItens").value(2))
                .andExpect(jsonPath("$.pedidos[0].total").value(99.80))
                .andExpect(jsonPath("$.pedidos[0].status").value("AGUARDANDO_VALIDACAO"))
                .andExpect(jsonPath("$.pedidos[0].criadoEm").exists());
    }

    @Test
    @DisplayName("T37 detalhe de entrega traz os campos de sempre mais endereço, cliente, itens, subtotal e total")
    void deveTrazerDetalheCompleto_quandoPedidoComEntregaEEndereco() throws Exception {
        UUID loja = lojaDemo();
        Formas formas = formas(loja, true);
        UUID pedido = pedidoEm(loja, formas, 8, BASE, "AGUARDANDO_VALIDACAO", novoCliente(loja, "Ana", null, "5511999990000"),
                pretaM(), 2);
        jdbc.update("""
                INSERT INTO pedido_endereco (pedido_id, cep, logradouro, numero, bairro, cidade, uf)
                VALUES (?, '01310100', 'Avenida Paulista', '1000', 'Bela Vista', 'São Paulo', 'SP')
                """, pedido);
        // Segundo item no mesmo carrinho: a leitura em lote junta as duas linhas num carrinho só.
        jdbc.update("""
                INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade)
                SELECT p.carrinho_id, v.id, 1 FROM pedido p, variante v JOIN produto pr ON pr.id = v.produto_id
                WHERE p.id = ? AND pr.nome = 'Camisa Básica' AND v.quantidade_estoque = 8
                """, pedido);

        mvc.perform(get("/api/pedidos/{id}", pedido))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pedido.toString()))
                .andExpect(jsonPath("$.numero").value(8))
                .andExpect(jsonPath("$.status").value("AGUARDANDO_VALIDACAO"))
                .andExpect(jsonPath("$.formaEntrega").value("Entrega IT"))
                .andExpect(jsonPath("$.formaPagamento").value("Pix IT"))
                .andExpect(jsonPath("$.exigeEndereco").value(true))
                .andExpect(jsonPath("$.endereco.logradouro").value("Avenida Paulista"))
                .andExpect(jsonPath("$.endereco.uf").value("SP"))
                .andExpect(jsonPath("$.cliente").value("Ana"))
                .andExpect(jsonPath("$.criadoEm").exists())
                .andExpect(jsonPath("$.itens", hasSize(2)))
                .andExpect(jsonPath("$.itens[*].nome",
                        containsInAnyOrder("Camisa Básica (Preta / M)", "Camisa Básica (Branca / M)")))
                .andExpect(jsonPath("$.itens[?(@.nome == 'Camisa Básica (Preta / M)')].quantidade", contains(2)))
                .andExpect(jsonPath("$.itens[?(@.nome == 'Camisa Básica (Preta / M)')].precoUnitario", contains(49.90)))
                .andExpect(jsonPath("$.itens[?(@.nome == 'Camisa Básica (Preta / M)')].subtotal", contains(99.80)))
                .andExpect(jsonPath("$.quantidadeItens").value(3))
                .andExpect(jsonPath("$.subtotalItens").value(149.70))
                .andExpect(jsonPath("$.frete").value(nullValue()))
                .andExpect(jsonPath("$.total").value(149.70));
    }

    @Test
    @DisplayName("T37 detalhe usa o total e o frete gravados quando o pedido já foi validado")
    void deveUsarTotalEFreteGravados_quandoPedidoValidado() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, true), 9, BASE, "AGUARDANDO_PAGAMENTO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 2);
        jdbc.update("UPDATE pedido SET frete = 15.00, valor_total = 100.00 WHERE id = ?", pedido);

        mvc.perform(get("/api/pedidos/{id}", pedido))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.frete").value(15.00))
                .andExpect(jsonPath("$.subtotalItens").value(99.80))
                .andExpect(jsonPath("$.total").value(100.00));
    }

    private ResultActions validar(UUID pedido, String corpo) throws Exception {
        return mvc.perform(post("/api/pedidos/{id}/validar", pedido).contentType(MediaType.APPLICATION_JSON)
                .content(corpo));
    }

    private Map<String, Object> gravado(UUID pedido) {
        return jdbc.queryForMap("SELECT status, frete, valor_total FROM pedido WHERE id = ?", pedido);
    }

    @Test
    @DisplayName("T38 validar entrega com frete 15,00 responde 200 com AGUARDANDO_PAGAMENTO e grava frete e total")
    void deveValidarEGravarFreteETotal_quandoEntregaComFrete() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, true), 10, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 2);

        validar(pedido, "{\"frete\": 15.00}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pedido.toString()))
                .andExpect(jsonPath("$.status").value("AGUARDANDO_PAGAMENTO"))
                .andExpect(jsonPath("$.subtotalItens").value(99.80))
                .andExpect(jsonPath("$.frete").value(15.00))
                .andExpect(jsonPath("$.total").value(114.80));

        assertThat(gravado(pedido)).containsEntry("status", "AGUARDANDO_PAGAMENTO")
                .containsEntry("frete", new BigDecimal("15.00"))
                .containsEntry("valor_total", new BigDecimal("114.80"));
    }

    @Test
    @DisplayName("validar retirada sem frete grava frete nulo e total igual aos itens")
    void deveValidarComFreteNulo_quandoRetiradaSemFrete() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, false), 11, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 2);

        validar(pedido, "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_PAGAMENTO"))
                .andExpect(jsonPath("$.frete").value(nullValue()))
                .andExpect(jsonPath("$.total").value(99.80));

        assertThat(gravado(pedido)).containsEntry("frete", null).containsEntry("valor_total", new BigDecimal("99.80"));
    }

    @Test
    @DisplayName("T39 validar com frete negativo responde 400 com erro e não muda o pedido")
    void deveResponder400ENaoMudarOPedido_quandoFreteInvalido() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, true), 12, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 1);

        validar(pedido, "{\"frete\": -1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("O frete deve estar entre 0,00 e 99.999,99."));

        assertThat(gravado(pedido)).containsEntry("status", "AGUARDANDO_VALIDACAO").containsEntry("frete", null);
    }

    @Test
    @DisplayName("T39 validar com corpo malformado ou frete não numérico responde 400 com erro fixo")
    void deveResponder400ComErroFixo_quandoCorpoMalformado() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, true), 13, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 1);

        validar(pedido, "{\"frete\": \"abc\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Corpo inválido."));
        validar(pedido, "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Corpo inválido."));
    }

    @Test
    @DisplayName("validar pedido que não aguarda validação responde 409 com a mensagem")
    void deveResponder409_quandoPedidoJaAguardaPagamento() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, true), 14, BASE, "AGUARDANDO_PAGAMENTO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 1);

        validar(pedido, "{\"frete\": 15.00}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Este pedido não está aguardando validação."));
    }

    @Test
    @DisplayName("T36 validar pedido de outra empresa ou inexistente responde 404, nunca 409")
    void deveResponder404_quandoValidarPedidoDeOutraEmpresaOuInexistente() throws Exception {
        UUID deOutra = pedido(outraEmpresa(), 7003, "Entrega Outra", "Cartão Outra");

        validar(deOutra, "{\"frete\": 15.00}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
        validar(UUID.randomUUID(), "{\"frete\": 15.00}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
    }

    private ResultActions acao(String acao, Object id) throws Exception {
        return mvc.perform(post("/api/pedidos/{id}/" + acao, id));
    }

    private int estoqueDe(UUID variante) {
        return jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante);
    }

    private String statusDoCarrinhoDe(UUID pedido) {
        return jdbc.queryForObject(
                "SELECT c.status FROM carrinho c JOIN pedido p ON p.carrinho_id = c.id WHERE p.id = ?", String.class,
                pedido);
    }

    @Test
    @DisplayName("T40 cancelar responde 200 CANCELADO, devolve o estoque, abandona o carrinho; o segundo POST é 409")
    void deveCancelarDevolverEstoqueEAbandonarCarrinho_quandoPedidoAguardaValidacao() throws Exception {
        UUID loja = lojaDemo();
        UUID variante = pretaM();
        int antes = estoqueDe(variante);
        UUID pedido = pedidoEm(loja, formas(loja, false), 20, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), variante, 2);

        acao("cancelar", pedido)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pedido.toString()))
                .andExpect(jsonPath("$.status").value("CANCELADO"));

        assertThat(gravado(pedido)).containsEntry("status", "CANCELADO");
        assertThat(statusDoCarrinhoDe(pedido)).isEqualTo("ABANDONADO");
        assertThat(estoqueDe(variante)).isEqualTo(antes + 2);
        acao("cancelar", pedido)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Este pedido não está aguardando validação."));
        assertThat(estoqueDe(variante)).isEqualTo(antes + 2);
    }

    @Test
    @DisplayName("concluir responde 200 CONCLUIDO sem mexer no carrinho nem no estoque")
    void deveConcluirSemTocarCarrinhoNemEstoque_quandoPedidoAguardaPagamento() throws Exception {
        UUID loja = lojaDemo();
        UUID variante = pretaM();
        int antes = estoqueDe(variante);
        UUID pedido = pedidoEm(loja, formas(loja, false), 21, BASE, "AGUARDANDO_PAGAMENTO",
                novoCliente(loja, "Ana", null, "5511999990000"), variante, 2);

        acao("concluir", pedido)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONCLUIDO"));

        assertThat(gravado(pedido)).containsEntry("status", "CONCLUIDO");
        assertThat(statusDoCarrinhoDe(pedido)).isEqualTo("CONVERTIDO");
        assertThat(estoqueDe(variante)).isEqualTo(antes);
    }

    @Test
    @DisplayName("T41 concluir um pedido que ainda aguarda validação responde 409 com a mensagem e não muda o pedido")
    void deveResponder409_quandoConcluirPedidoQueAguardaValidacao() throws Exception {
        UUID loja = lojaDemo();
        UUID pedido = pedidoEm(loja, formas(loja, false), 22, BASE, "AGUARDANDO_VALIDACAO",
                novoCliente(loja, "Ana", null, "5511999990000"), pretaM(), 1);

        acao("concluir", pedido)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Este pedido não está aguardando pagamento."));

        assertThat(gravado(pedido)).containsEntry("status", "AGUARDANDO_VALIDACAO");
    }

    @Test
    @DisplayName("T36 cancelar e concluir pedido de outra empresa ou inexistente respondem 404, nunca 409")
    void deveResponder404_quandoCancelarOuConcluirPedidoDeOutraEmpresaOuInexistente() throws Exception {
        UUID deOutra = pedido(outraEmpresa(), 7004, "Entrega Outra", "Cartão Outra");

        acao("cancelar", deOutra).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
        acao("concluir", deOutra).andExpect(status().isNotFound());
        acao("cancelar", UUID.randomUUID()).andExpect(status().isNotFound());
        assertThat(gravado(deOutra)).containsEntry("status", "AGUARDANDO_VALIDACAO");
    }

    @Test
    @DisplayName("T42 id malformado numa ação responde 400 com erro fixo")
    void deveResponder400_quandoIdMalformadoNaAcao() throws Exception {
        acao("cancelar", "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }
}
