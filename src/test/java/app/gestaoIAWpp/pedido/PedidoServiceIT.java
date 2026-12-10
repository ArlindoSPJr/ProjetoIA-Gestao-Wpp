package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import({TestcontainersConfiguration.class, PedidoService.class})
class PedidoServiceIT {

	@Autowired
	PedidoService service;

	@Autowired
	JdbcTemplate jdbc;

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
}
