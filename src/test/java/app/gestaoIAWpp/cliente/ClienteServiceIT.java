package app.gestaoIAWpp.cliente;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import({TestcontainersConfiguration.class, ClienteService.class})
class ClienteServiceIT {

	private static final String USER_ID = "BR.SIM5511999990000";

	@Autowired
	ClienteService service;

	@Autowired
	JdbcTemplate jdbc;

	private UUID empresaDoSeed() {
		return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
	}

	@Test
	@DisplayName("T08 cliente novo é criado e o segundo identificar devolve o mesmo")
	void deveCriarEReaproveitarCliente_quandoIdentificaDuasVezes() {
		UUID empresa = empresaDoSeed();

		ClienteResumo primeiro = service.identificar(empresa, USER_ID, "5511999990000");
		ClienteResumo segundo = service.identificar(empresa, USER_ID, "5511999990000");

		assertThat(segundo.id()).isEqualTo(primeiro.id());
		assertThat(segundo.userId()).isEqualTo(USER_ID);
		assertThat(segundo.telefone()).isEqualTo("5511999990000");
		assertThat(segundo).isEqualTo(primeiro);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM cliente WHERE user_id = ?", Integer.class, USER_ID))
				.isEqualTo(1);
	}

	@Test
	@DisplayName("RN11 buscar devolve o ClienteResumo de um cliente já identificado")
	void deveDevolverResumoDoCliente_quandoBuscaClienteIdentificado() {
		UUID empresa = empresaDoSeed();
		ClienteResumo identificado = service.identificar(empresa, USER_ID, "5511999990000");

		Optional<ClienteResumo> buscado = service.buscar(empresa, USER_ID);

		assertThat(buscado).contains(identificado);
		assertThat(buscado.get().userId()).isEqualTo(USER_ID);
		assertThat(buscado.get().telefone()).isEqualTo("5511999990000");
	}

	@Test
	@DisplayName("RN11 buscar devolve vazio quando o cliente não existe")
	void deveDevolverVazio_quandoBuscaClienteInexistente() {
		assertThat(service.buscar(empresaDoSeed(), "BR.SIM5500000000000")).isEmpty();
	}

	@Test
	@DisplayName("resumos devolve só os clientes da empresa pedida, com nome e nome do perfil")
	void deveDevolverSoClientesDaEmpresa_quandoResumosRecebeIdsDeDuasEmpresas() {
		UUID empresaA = empresaDoSeed();
		UUID empresaB = insereEmpresa("12345678901");
		UUID clienteA = insereCliente(empresaA, "BR.SIM5511999990001", "5511999990001", "Maria Souza", "Maria WA");
		UUID clienteB = insereCliente(empresaB, "BR.SIM5511999990002", "5511999990002", "João Lima", "João WA");

		Map<UUID, ClienteResumo> resumos = service.resumos(empresaA, List.of(clienteA, clienteB));

		assertThat(resumos).containsOnlyKeys(clienteA);
		ClienteResumo resumo = resumos.get(clienteA);
		assertThat(resumo.userId()).isEqualTo("BR.SIM5511999990001");
		assertThat(resumo.telefone()).isEqualTo("5511999990001");
		assertThat(resumo.nome()).isEqualTo("Maria Souza");
		assertThat(resumo.nomePerfil()).isEqualTo("Maria WA");
	}

	@ParameterizedTest
	@ValueSource(strings = {"+5511999990000", "123456789", "1234567890123456"})
	@DisplayName("T28 telefone fora do formato é recusado")
	void deveRecusarTelefoneForaDoFormato_quandoInsereCliente(String telefone) {
		UUID empresa = empresaDoSeed();

		assertThatThrownBy(() -> service.identificar(empresa, "u-" + telefone, telefone))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"1234567890", "123456789012345"})
	@DisplayName("T28 telefone nos limites 10 e 15 dígitos é aceito")
	void deveAceitarTelefoneNoLimite_quandoInsereCliente(String telefone) {
		UUID empresa = empresaDoSeed();

		ClienteResumo cliente = service.identificar(empresa, "u-" + telefone, telefone);

		assertThat(cliente.telefone()).isEqualTo(telefone);
	}

	@Test
	@DisplayName("T28 documento de empresa com 13 dígitos é recusado")
	void deveRecusarDocumentoForaDoFormato_quandoInsereEmpresa() {
		assertThatThrownBy(() -> insereEmpresa("1234567890123"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("T28 documento de empresa com 11 dígitos é aceito")
	void deveAceitarDocumentoCpf_quandoInsereEmpresa() {
		assertThatCode(() -> insereEmpresa("12345678901")).doesNotThrowAnyException();
	}

	private UUID insereEmpresa(String documento) {
		return jdbc.queryForObject(
				"INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('R', 'N', ?) RETURNING id",
				UUID.class, documento);
	}

	private UUID insereCliente(UUID empresaId, String userId, String telefone, String nome, String nomePerfil) {
		return jdbc.queryForObject("""
				INSERT INTO cliente (empresa_id, user_id, telefone, nome, nome_perfil)
				VALUES (?, ?, ?, ?, ?) RETURNING id
				""", UUID.class, empresaId, userId, telefone, nome, nomePerfil);
	}

}
