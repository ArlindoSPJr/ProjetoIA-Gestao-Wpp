package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.carrinho.CarrinhoService;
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
@Import({TestcontainersConfiguration.class, PedidoService.class, CarrinhoService.class, ProdutoService.class})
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
				INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status)
				VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO') RETURNING id
				""", UUID.class, empresa, cliente, carrinhoId, entregaId, pagamentoId);
		jdbc.update("""
				INSERT INTO pedido_endereco (pedido_id, cep, logradouro, numero, bairro, cidade, uf)
				VALUES (?, '01310100', 'Avenida Paulista', '1000', 'Bela Vista', 'São Paulo', 'SP')
				""", pedidoId);
		return pedidoId;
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
	@DisplayName("T18 consultarFormas devolve listas vazias quando a empresa não tem formas")
	void deveDevolverListasVazias_quandoEmpresaNaoTemFormas() {
		UUID empresaNova = novaEmpresa("12345678000195");

		FormasDisponiveis formas = service.consultarFormas(empresaNova);

		assertThat(formas.entregas()).isEmpty();
		assertThat(formas.pagamentos()).isEmpty();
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
	@DisplayName("Pedido completo grava pedido e endereço normalizado, mantém o carrinho ABERTO e publica o evento")
	void deveGravarPedidoEEndereco_eManterCarrinhoAberto_quandoPedidoCompleto() {
		UUID empresa = lojaDemo();
		UUID cliente = clienteComCarrinho(empresa);
		UUID entregaId = formaDaLojaDemo("forma_entrega", empresa, "Entrega própria");
		UUID pagamentoId = formaDaLojaDemo("forma_pagamento", empresa, "Pix");

		PedidoResumo resumo = service.finalizar(empresa, cliente, new NovoPedido(entregaId, enderecoSujo(), pagamentoId));
		em.flush();

		assertThat(resumo.status()).isEqualTo(StatusPedido.AGUARDANDO_VALIDACAO);
		assertThat(resumo.formaEntrega()).isEqualTo("Entrega própria");
		assertThat(resumo.formaPagamento()).isEqualTo("Pix");
		Map<String, Object> pedido = jdbc.queryForMap("""
				SELECT p.id, p.status, p.forma_entrega_id, p.forma_pagamento_id, c.status AS status_carrinho
				FROM pedido p JOIN carrinho c ON c.id = p.carrinho_id WHERE p.cliente_id = ?
				""", cliente);
		assertThat(pedido).containsEntry("id", resumo.id()).containsEntry("status", "AGUARDANDO_VALIDACAO")
				.containsEntry("forma_entrega_id", entregaId).containsEntry("forma_pagamento_id", pagamentoId)
				.containsEntry("status_carrinho", "ABERTO");
		Map<String, Object> endereco = jdbc.queryForMap("SELECT cep, uf, logradouro FROM pedido_endereco WHERE pedido_id = ?",
				resumo.id());
		assertThat(endereco).containsEntry("cep", "01310100").containsEntry("uf", "SP")
				.containsEntry("logradouro", "Avenida Paulista");
		List<PedidoFinalizado> publicados = eventos.stream(PedidoFinalizado.class).toList();
		assertThat(publicados).containsExactly(new PedidoFinalizado(resumo.id(), empresa, cliente));
	}

	@Test
	@DisplayName("Pedido aguardando validação de outro cliente não bloqueia o finalizar")
	void devePermitirFinalizar_quandoOutroClienteTemPedidoAguardandoValidacao() {
		UUID empresa = lojaDemo();
		UUID entregaId = formaDaLojaDemo("forma_entrega", empresa, "Retirada na loja");
		UUID pagamentoId = formaDaLojaDemo("forma_pagamento", empresa, "Pix");
		UUID primeiro = clienteComCarrinho(empresa);
		UUID segundo = clienteComCarrinho(empresa);
		service.finalizar(empresa, primeiro, new NovoPedido(entregaId, null, pagamentoId));

		PedidoResumo resumo = service.finalizar(empresa, segundo, new NovoPedido(entregaId, null, pagamentoId));

		assertThat(resumo.status()).isEqualTo(StatusPedido.AGUARDANDO_VALIDACAO);
		assertThat(pedidosDe(segundo)).isEqualTo(1);
	}

	@Test
	@DisplayName("RN04 segundo finalizar do mesmo cliente é recusado e não grava outro pedido")
	void deveRecusarSegundoFinalizar_quandoClienteJaTemPedidoAguardandoValidacao() {
		UUID empresa = lojaDemo();
		UUID entregaId = formaDaLojaDemo("forma_entrega", empresa, "Retirada na loja");
		UUID pagamentoId = formaDaLojaDemo("forma_pagamento", empresa, "Pix");
		UUID cliente = clienteComCarrinho(empresa);
		service.finalizar(empresa, cliente, new NovoPedido(entregaId, null, pagamentoId));

		assertThatThrownBy(() -> service.finalizar(empresa, cliente, new NovoPedido(entregaId, null, pagamentoId)))
				.isInstanceOf(PedidoJaAguardandoValidacaoException.class);

		assertThat(pedidosDe(cliente)).isEqualTo(1);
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
	@DisplayName("T45 reiniciarDemo de empresa sem pedidos não falha e não toca nos pedidos de outra empresa")
	void deveManterPedidosDeOutraEmpresa_quandoReiniciarDemoDeEmpresaSemPedidos() {
		UUID empresaSemPedidos = novaEmpresa("12345678000195");
		UUID outra = novaEmpresa("98765432000198");
		pedidoComEnderecoPorJdbc(outra);

		service.reiniciarDemo(empresaSemPedidos);

		assertThat(contar("pedido", outra)).isEqualTo(1);
		assertThat(contar("pedido_endereco", outra)).isEqualTo(1);
	}
}
