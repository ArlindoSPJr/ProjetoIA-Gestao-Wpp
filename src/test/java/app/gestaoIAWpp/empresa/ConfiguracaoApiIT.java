package app.gestaoIAWpp.empresa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
 * Contrato HTTP de {@code /api/empresa/configuracao} (RN18; T56, T57): aplicação inteira, SQL real e PostgreSQL via
 * Testcontainers. A empresa atual é a Loja Demo, que a V12 já criou com o limite 3. O MockMvc roda na thread do teste,
 * então o JDBC do teste e o controller enxergam os mesmos dados e tudo reverte no fim.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ConfiguracaoApiIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	ConfiguracaoEmpresaService configuracoes;

	private ResultActions gravar(String corpo) throws Exception {
		return mvc.perform(put("/api/empresa/configuracao").contentType(MediaType.APPLICATION_JSON).content(corpo));
	}

	@Test
	@DisplayName("T56 o GET devolve o limite 3 que a migration deu à empresa")
	void deveDevolverOLimite3_quandoEmpresaVemDaMigration() throws Exception {
		mvc.perform(get("/api/empresa/configuracao"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.limiteEstoqueBaixo").value(3));
	}

	@ParameterizedTest(name = "limite {0}")
	@ValueSource(ints = { 0, 9999 })
	@DisplayName("T56 o PUT grava os limites da faixa e o GET devolve o gravado")
	void deveGravar_quandoLimiteNosExtremosDaFaixa(int limite) throws Exception {
		gravar("{\"limiteEstoqueBaixo\":" + limite + "}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.limiteEstoqueBaixo").value(limite));

		mvc.perform(get("/api/empresa/configuracao"))
				.andExpect(jsonPath("$.limiteEstoqueBaixo").value(limite));
	}

	@ParameterizedTest(name = "corpo {0}")
	@ValueSource(strings = {
			"{\"limiteEstoqueBaixo\":-1}",
			"{\"limiteEstoqueBaixo\":10000}",
			"{\"limiteEstoqueBaixo\":99999999999}",
			"{}",
			"{\"limiteEstoqueBaixo\":null}",
			"{\"limiteEstoqueBaixo\":\"a\"}",
			"{\"limiteEstoqueBaixo\":\"3\"}",
			"{\"limiteEstoqueBaixo\":3.5}",
			"{" })
	@DisplayName("T56 o PUT recusa limite fora da faixa, ausente, não inteiro ou corpo malformado e não grava")
	void deveRecusarCom400_quandoCorpoInvalido(String corpo) throws Exception {
		gravar(corpo)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erro").isString());

		mvc.perform(get("/api/empresa/configuracao"))
				.andExpect(jsonPath("$.limiteEstoqueBaixo").value(3));
	}

	@Test
	@DisplayName("T56 o 400 de limite fora da faixa traz a mensagem que o painel mostra")
	void deveTrazerAMensagemDoLimite_quandoForaDaFaixa() throws Exception {
		gravar("{\"limiteEstoqueBaixo\":10000}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erro").value("O limite de estoque baixo deve ser um número inteiro de 0 a 9.999."));
	}

	@Test
	@DisplayName("T57 a configuração é por empresa: gravar numa não muda a outra")
	void deveManterCadaEmpresaComOSeuLimite_quandoUmaGrava() throws Exception {
		UUID outraEmpresa = jdbc.queryForObject("""
				INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
				RETURNING id
				""", UUID.class);
		assertThat(configuracoes.ver(outraEmpresa)).isEqualTo(new ConfiguracaoEmpresa(3));

		gravar("{\"limiteEstoqueBaixo\":8}").andExpect(status().isOk());

		assertThat(configuracoes.ver(outraEmpresa)).isEqualTo(new ConfiguracaoEmpresa(3));
		configuracoes.atualizar(outraEmpresa, 50);
		assertThat(configuracoes.ver(outraEmpresa)).isEqualTo(new ConfiguracaoEmpresa(50));
		mvc.perform(get("/api/empresa/configuracao")).andExpect(jsonPath("$.limiteEstoqueBaixo").value(8));
	}
}
