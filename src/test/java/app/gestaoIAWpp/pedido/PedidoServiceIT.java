package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.produto.ProdutoService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@RecordApplicationEvents
@Import({TestcontainersConfiguration.class, PedidoService.class, CarrinhoService.class, ClienteService.class,
        ProdutoService.class})
class PedidoServiceIT {

    @Autowired
    PedidoService service;

    @Autowired
    CarrinhoService carrinho;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    ApplicationEvents eventos;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID novoCliente(UUID empresa) {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    /** Cliente da Loja Demo com uma unidade da Camisa Básica de maior estoque no carrinho. */
    private UUID clienteComCarrinho(UUID empresa) {
        UUID cliente = novoCliente(empresa);
        UUID variante = jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' ORDER BY v.quantidade_estoque DESC LIMIT 1
                """, UUID.class);
        carrinho.adicionar(empresa, cliente, variante, 1);
        return cliente;
    }

    /** Cliente de outra empresa com uma unidade de uma variante própria dela no carrinho. */
    private UUID clienteComCarrinhoDe(UUID empresa) {
        UUID cliente = novoCliente(empresa);
        UUID produto = jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome) VALUES (?, 'Boné') RETURNING id", UUID.class, empresa);
        UUID variante = jdbc.queryForObject(
                "INSERT INTO variante (produto_id, preco, quantidade_estoque) VALUES (?, 30.00, 5) RETURNING id",
                UUID.class, produto);
        carrinho.adicionar(empresa, cliente, variante, 1);
        return cliente;
    }

    private PedidoResumo finalizarNaLojaDemo(UUID empresa) {
        UUID cliente = clienteComCarrinho(empresa);
        return service.finalizar(empresa, cliente, new NovoPedido(
                formaDaLojaDemo("forma_entrega", empresa, "Retirada na loja"), null,
                formaDaLojaDemo("forma_pagamento", empresa, "Pix")));
    }

    private UUID formaDaLojaDemo(String tabela, UUID empresa, String nome) {
        return jdbc.queryForObject("SELECT id FROM " + tabela + " WHERE empresa_id = ? AND nome = ?", UUID.class,
                empresa, nome);
    }

    private Endereco enderecoSujo() {
        return new Endereco("01310-100", " Avenida Paulista ", "1000", null, "Bela Vista", "São Paulo", " sp ");
    }

    private int pedidosDe(UUID cliente) {
        em.flush();
        return jdbc.queryForObject("SELECT count(*) FROM pedido WHERE cliente_id = ?", Integer.class, cliente);
    }

    private UUID novaEmpresa(String documento) {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Loja LTDA', 'Loja', ?) RETURNING id
                """, UUID.class, documento);
    }

    private UUID entrega(UUID empresa, String nome, boolean exigeEndereco, boolean ativo) {
        return jdbc.queryForObject("""
                INSERT INTO forma_entrega (empresa_id, nome, exige_endereco, ativo)
                VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, nome, exigeEndereco, ativo);
    }

    private UUID pagamento(UUID empresa, String nome, boolean ativo) {
        return jdbc.queryForObject("""
                INSERT INTO forma_pagamento (empresa_id, nome, ativo)
                VALUES (?, ?, ?) RETURNING id
                """, UUID.class, empresa, nome, ativo);
    }

    /** Pedido com endereço da empresa, todo por JDBC: cliente, carrinho aberto, formas e pedido. */
    private UUID pedidoComEnderecoPorJdbc(UUID empresa) {
        UUID cliente = novoCliente(empresa);
        UUID carrinhoId = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        UUID entregaId = entrega(empresa, "Motoboy", true, true);
        UUID pagamentoId = pagamento(empresa, "Pix", true);
        UUID pedidoId = jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', (SELECT coalesce(max(numero), 0) + 1 FROM pedido WHERE empresa_id = ?)) RETURNING id
                """, UUID.class, empresa, cliente, carrinhoId, entregaId, pagamentoId, empresa);
        jdbc.update("""
                INSERT INTO pedido_endereco (pedido_id, cep, logradouro, numero, bairro, cidade, uf)
                VALUES (?, '01310100', 'Avenida Paulista', '1000', 'Bela Vista', 'São Paulo', 'SP')
                """, pedidoId);
        return pedidoId;
    }

    /** Pedido da empresa por JDBC, com as formas e o número dados. */
    private UUID pedidoPorJdbc(UUID empresa, UUID entregaId, UUID pagamentoId, int numero) {
        UUID cliente = novoCliente(empresa);
        UUID carrinhoId = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', ?) RETURNING id
                """, UUID.class, empresa, cliente, carrinhoId, entregaId, pagamentoId, numero);
    }

    private int contar(String tabelaDoPedido, UUID empresa) {
        em.flush();
        String sql = tabelaDoPedido.equals("pedido")
                ? "SELECT count(*) FROM pedido WHERE empresa_id = ?"
                : "SELECT count(*) FROM pedido_endereco e JOIN pedido p ON p.id = e.pedido_id WHERE p.empresa_id = ?";
        return jdbc.queryForObject(sql, Integer.class, empresa);
    }

    private int carrinhosDa(UUID empresa) {
        return jdbc.queryForObject("SELECT count(*) FROM carrinho WHERE empresa_id = ?", Integer.class, empresa);
    }

    @Test
    @DisplayName("T18 consultarFormas devolve só as ativas da empresa, por nome, com exigeEndereco")
    void deveDevolverSoAsAtivasDaEmpresaOrdenadasPorNome_quandoConsultarFormas() {
        UUID empresaA = novaEmpresa("12345678000195");
        UUID empresaB = novaEmpresa("98765432000198");
        // Inseridas fora da ordem alfabética para provar a ordenação por nome.
        UUID retirada = entrega(empresaA, "Retirada", false, true);
        UUID motoboy = entrega(empresaA, "Motoboy", true, true);
        entrega(empresaA, "Correios", true, false);
        UUID pix = pagamento(empresaA, "Pix", true);
        UUID dinheiro = pagamento(empresaA, "Dinheiro", true);
        pagamento(empresaA, "Boleto", false);
        entrega(empresaB, "Drone", true, true);
        pagamento(empresaB, "Cripto", true);

        FormasDisponiveis formas = service.consultarFormas(empresaA);

        assertThat(formas.entregas()).containsExactly(
                new FormaEntregaResumo(motoboy, "Motoboy", true),
                new FormaEntregaResumo(retirada, "Retirada", false));
        assertThat(formas.pagamentos()).containsExactly(
                new FormaPagamentoResumo(dinheiro, "Dinheiro"),
                new FormaPagamentoResumo(pix, "Pix"));
    }

    @Test
    @DisplayName("T49 formas de outra empresa viram pendência e nada é gravado")
    void devePendenciarAsDuasFormas_quandoIdsSaoDeOutraEmpresa() {
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID outraEmpresa = novaEmpresa("12345678000195");
        UUID entregaDaOutra = entrega(outraEmpresa, "Drone", false, true);
        UUID pagamentoDaOutra = pagamento(outraEmpresa, "Cripto", true);

        assertThatThrownBy(() -> service.finalizar(empresa, cliente,
                new NovoPedido(entregaDaOutra, null, pagamentoDaOutra)))
                .isInstanceOfSatisfying(PedidoIncompletoException.class, e -> {
                    assertThat(e.getPendencias()).containsExactly("forma de entrega", "forma de pagamento");
                    assertThat(e.getMessage()).doesNotContain("Drone").doesNotContain("Cripto");
                });

        assertThat(pedidosDe(cliente)).isZero();
    }

    @Test
    @DisplayName("RN01 formas inativas da própria empresa viram pendência e nada é gravado")
    void devePendenciarAsDuasFormas_quandoIdsSaoDeFormasInativasDaPropriaEmpresa() {
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID entregaInativa = entrega(empresa, "Entrega suspensa", false, false);
        UUID pagamentoInativo = pagamento(empresa, "Pagamento suspenso", false);

        assertThatThrownBy(() -> service.finalizar(empresa, cliente,
                new NovoPedido(entregaInativa, null, pagamentoInativo)))
                .isInstanceOfSatisfying(PedidoIncompletoException.class,
                        e -> assertThat(e.getPendencias()).containsExactly("forma de entrega", "forma de pagamento"));

        assertThat(pedidosDe(cliente)).isZero();
    }

    @Test
    @DisplayName("Pedido completo grava pedido e endereço normalizado, converte o carrinho e publica o evento")
    void deveGravarPedidoEEndereco_eConverterOCarrinho_quandoPedidoCompleto() {
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID entregaId = formaDaLojaDemo("forma_entrega", empresa, "Entrega própria");
        UUID pagamentoId = formaDaLojaDemo("forma_pagamento", empresa, "Pix");

        PedidoResumo resumo = service.finalizar(empresa, cliente, new NovoPedido(entregaId, enderecoSujo(), pagamentoId));
        em.flush();

        assertThat(resumo.numero()).isEqualTo(1);
        assertThat(resumo.status()).isEqualTo(StatusPedido.AGUARDANDO_VALIDACAO);
        assertThat(resumo.formaEntrega()).isEqualTo("Entrega própria");
        assertThat(resumo.formaPagamento()).isEqualTo("Pix");
        Map<String, Object> pedido = jdbc.queryForMap("""
                SELECT p.id, p.numero, p.status, p.forma_entrega_id, p.forma_pagamento_id, c.status AS status_carrinho
                FROM pedido p JOIN carrinho c ON c.id = p.carrinho_id WHERE p.cliente_id = ?
                """, cliente);
        assertThat(pedido).containsEntry("id", resumo.id()).containsEntry("numero", 1)
                .containsEntry("status", "AGUARDANDO_VALIDACAO")
                .containsEntry("forma_entrega_id", entregaId).containsEntry("forma_pagamento_id", pagamentoId)
                .containsEntry("status_carrinho", "CONVERTIDO");
        Map<String, Object> endereco = jdbc.queryForMap("SELECT cep, uf, logradouro FROM pedido_endereco WHERE pedido_id = ?",
                resumo.id());
        assertThat(endereco).containsEntry("cep", "01310100").containsEntry("uf", "SP")
                .containsEntry("logradouro", "Avenida Paulista");
        List<PedidoFinalizado> publicados = eventos.stream(PedidoFinalizado.class).toList();
        assertThat(publicados).containsExactly(new PedidoFinalizado(resumo.id(), empresa, cliente));
    }

    @Test
    @DisplayName("T45 depois do finalizar o próximo item cria carrinho novo e os itens do pedido ficam como estavam")
    void deveCriarCarrinhoNovoSemMexerNosItensDoPedido_quandoClienteComprarDeNovoDepoisDeFinalizar() {
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID carrinhoDoPedido = carrinho.idDoAberto(empresa, cliente).orElseThrow();
        PedidoResumo resumo = service.finalizar(empresa, cliente, new NovoPedido(
                formaDaLojaDemo("forma_entrega", empresa, "Retirada na loja"), null,
                formaDaLojaDemo("forma_pagamento", empresa, "Pix")));
        UUID polo = jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id WHERE p.nome = 'Camisa Polo'
                """, UUID.class);

        assertThat(carrinho.ver(empresa, cliente).itens()).isEmpty();
        carrinho.adicionar(empresa, cliente, polo, 1);
        em.flush();

        UUID novo = carrinho.idDoAberto(empresa, cliente).orElseThrow();
        assertThat(novo).isNotEqualTo(carrinhoDoPedido);
        assertThat(carrinho.ver(empresa, cliente).itens()).singleElement()
                .satisfies(i -> assertThat(i.varianteId()).isEqualTo(polo));
        assertThat(service.detalhe(empresa, resumo.id()).orElseThrow().itens()).singleElement()
                .satisfies(i -> assertThat(i.quantidade()).isEqualTo(1));
        assertThat(jdbc.queryForObject("SELECT carrinho_id FROM pedido WHERE id = ?", UUID.class, resumo.id()))
                .isEqualTo(carrinhoDoPedido);
    }

    @Test
    @DisplayName("T45 reiniciarDemo apaga pedidos e endereços só da empresa e o reset do carrinho não falha por FK")
    void deveApagarPedidosEEnderecosSoDaEmpresa_eLiberarOResetDoCarrinho_quandoReiniciarDemo() {
        UUID empresaA = lojaDemo();
        UUID clienteA = clienteComCarrinho(empresaA);
        UUID entregaId = formaDaLojaDemo("forma_entrega", empresaA, "Entrega própria");
        UUID pagamentoId = formaDaLojaDemo("forma_pagamento", empresaA, "Pix");
        service.finalizar(empresaA, clienteA, new NovoPedido(entregaId, enderecoSujo(), pagamentoId));
        UUID empresaB = novaEmpresa("12345678000195");
        pedidoComEnderecoPorJdbc(empresaB);
        assertThat(contar("pedido_endereco", empresaA)).isEqualTo(1);

        service.reiniciarDemo(empresaA);

        assertThat(contar("pedido", empresaA)).isZero();
        assertThat(contar("pedido_endereco", empresaA)).isZero();
        assertThat(contar("pedido", empresaB)).isEqualTo(1);
        assertThat(contar("pedido_endereco", empresaB)).isEqualTo(1);
        carrinho.reiniciarDemo(empresaA);
        assertThat(carrinhosDa(empresaA)).isZero();
    }

    @Test
    @DisplayName("T23 numera por empresa sem repetir, e a empresa sem linha no contador começa em 1")
    void deveNumerarPorEmpresaSemRepetir_quandoPedidosEmDuasEmpresas() {
        UUID lojaDemo = lojaDemo();
        UUID outra = novaEmpresa("12345678000195");
        UUID entregaOutra = entrega(outra, "Retirada", false, true);
        UUID pagamentoOutra = pagamento(outra, "Pix", true);

        PedidoResumo primeiro = finalizarNaLojaDemo(lojaDemo);
        PedidoResumo segundo = finalizarNaLojaDemo(lojaDemo);
        PedidoResumo daOutra = service.finalizar(outra, clienteComCarrinhoDe(outra),
                new NovoPedido(entregaOutra, null, pagamentoOutra));

        assertThat(primeiro.numero()).isEqualTo(1);
        assertThat(segundo.numero()).isEqualTo(2);
        assertThat(daOutra.numero()).isEqualTo(1);
    }

    @Test
    @DisplayName("T24 reiniciar a demo apaga os pedidos mas o contador continua a sequência")
    void deveContinuarASequencia_quandoDemoReiniciadaEntreOsPedidos() {
        UUID lojaDemo = lojaDemo();
        finalizarNaLojaDemo(lojaDemo);
        finalizarNaLojaDemo(lojaDemo);
        service.reiniciarDemo(lojaDemo);
        carrinho.reiniciarDemo(lojaDemo);

        PedidoResumo depois = finalizarNaLojaDemo(lojaDemo);

        assertThat(depois.numero()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT ultimo_numero FROM pedido_contador WHERE empresa_id = ?",
                Integer.class, lojaDemo)).isEqualTo(3);
    }

    @Test
    @DisplayName("resumo devolve o pedido da empresa com as formas pelo nome, inclusive inativas, e vazio para outra empresa")
    void deveDevolverResumoSoDoPedidoDaEmpresa_quandoResumo() {
        UUID empresa = novaEmpresa("12345678000195");
        UUID outra = novaEmpresa("98765432000198");
        UUID correios = entrega(empresa, "Correios", false, false);
        UUID boleto = pagamento(empresa, "Boleto", false);
        UUID pedido = pedidoPorJdbc(empresa, correios, boleto, 1);
        em.flush();
        em.clear();

        assertThat(service.resumo(empresa, pedido)).contains(
                new PedidoResumo(pedido, 1, StatusPedido.AGUARDANDO_VALIDACAO, "Correios", "Boleto", null));
        assertThat(service.resumo(outra, pedido)).isEmpty();
        assertThat(service.resumo(empresa, UUID.randomUUID())).isEmpty();
    }
}
