package app.gestaoIAWpp.empresa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * T64 (RN18): a V12 cria a configuração de toda empresa que já existia, com o limite de estoque baixo em 3, e liga o RLS.
 * Sem contexto Spring: o banco sobe até a V11 com a Loja Demo, recebe outra empresa e só então a V12 é aplicada.
 */
class EmpresaMigracaoV12IT {

	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

	private static JdbcTemplate jdbc;
	private static UUID lojaDemo;
	private static UUID outraEmpresa;

	@BeforeAll
	static void migrarComEmpresasExistentes() {
		POSTGRES.start();
		migrar("11");
		jdbc = new JdbcTemplate(
				new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
		lojaDemo = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
		outraEmpresa = jdbc.queryForObject("""
				INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
				RETURNING id
				""", UUID.class);

		migrar(null);
	}

	@AfterAll
	static void pararBanco() {
		POSTGRES.stop();
	}

	@AfterEach
	void restaurarOPadrao() {
		jdbc.update("UPDATE empresa_configuracao SET limite_estoque_baixo = 3");
	}

	private static void migrar(String alvo) {
		var configuracao = Flyway.configure()
				.dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
				.locations("classpath:db/migration", "classpath:db/demo");
		if (alvo != null) {
			configuracao.target(alvo);
		}
		configuracao.load().migrate();
	}

	@Test
	@DisplayName("T64 toda empresa que já existia ganha uma configuração com o limite 3")
	void deveCriarUmaConfiguracaoPorEmpresa_quandoMigrationAplicada() {
		List<UUID> comConfiguracao = jdbc.queryForList("SELECT empresa_id FROM empresa_configuracao", UUID.class);

		assertThat(comConfiguracao).containsExactlyInAnyOrder(lojaDemo, outraEmpresa);
		assertThat(jdbc.queryForList("SELECT DISTINCT limite_estoque_baixo FROM empresa_configuracao", Integer.class))
				.containsExactly(3);
	}

	@Test
	@DisplayName("T64 a tabela nasce com o RLS ligado")
	void deveLigarRls_quandoTabelaCriada() {
		assertThat(jdbc.queryForObject(
				"SELECT relrowsecurity FROM pg_class WHERE relname = 'empresa_configuracao' AND relkind = 'r'",
				Boolean.class)).isTrue();
	}

	@Test
	@DisplayName("RN18 o banco aceita os limites 0 e 9.999 e recusa o que está fora da faixa")
	void deveRecusarLimiteForaDaFaixa_quandoGravaDireto() {
		jdbc.update("UPDATE empresa_configuracao SET limite_estoque_baixo = 0 WHERE empresa_id = ?", lojaDemo);
		jdbc.update("UPDATE empresa_configuracao SET limite_estoque_baixo = 9999 WHERE empresa_id = ?", lojaDemo);

		assertThatThrownBy(() -> jdbc.update(
				"UPDATE empresa_configuracao SET limite_estoque_baixo = -1 WHERE empresa_id = ?", lojaDemo))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(
				"UPDATE empresa_configuracao SET limite_estoque_baixo = 10000 WHERE empresa_id = ?", lojaDemo))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("RN18 o banco recusa uma segunda configuração da mesma empresa")
	void deveRecusarConfiguracaoRepetida_quandoEmpresaJaTemUma() {
		assertThatThrownBy(() -> jdbc.update("INSERT INTO empresa_configuracao (empresa_id) VALUES (?)", lojaDemo))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
