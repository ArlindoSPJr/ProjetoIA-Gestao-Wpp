package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Contratos do {@link ConhecimentoService} contra um Postgres real com pgvector. Sem {@code @Transactional} na
 * classe: o commit e o rollback precisam acontecer de verdade (T33). O embedding é falso, nenhum teste chama a Voyage.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ConhecimentoServiceIT {

	private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
	private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";
	private static final String PERGUNTA = "Qual o prazo de entrega?";

	@TestConfiguration(proxyBeanMethods = false)
	static class EmbeddingFalsoConfiguration {

		@Bean
		@Primary
		EmbeddingModelFalso embeddingModelFalso() {
			return new EmbeddingModelFalso();
		}
	}

	@Autowired
	ConhecimentoService service;

	@Autowired
	EmbeddingModelFalso embedding;

	@Autowired
	JdbcTemplate jdbc;

	private UUID empresaA;
	private UUID empresaB;

	@BeforeEach
	void prepara() {
		embedding.reiniciar();
		empresaA = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
		empresaB = jdbc.queryForObject("""
				INSERT INTO empresa (razao_social, nome_fantasia, documento)
				VALUES ('Outra Loja LTDA', 'Outra Loja', ?) RETURNING id
				""", UUID.class, DOCUMENTO_OUTRA_EMPRESA);
	}

	@AfterEach
	void limpa() {
		jdbc.update("DELETE FROM trecho_documento");
		jdbc.update("DELETE FROM documento_loja");
		jdbc.update("DELETE FROM empresa WHERE documento = ?", DOCUMENTO_OUTRA_EMPRESA);
	}

	@Test
	@DisplayName("T32 cadastrar guarda o documento e um trecho por seção; listar devolve o mais recente primeiro")
	void deveGuardarDocumentoETrechos_quandoCadastrarTextoComDuasSecoes() {
		DocumentoResumo resumo = service.cadastrar(empresaA, texto("Entregas", """
				# Frete
				Entregamos em até 3 dias úteis.

				# Troca
				A troca é feita em até 7 dias.
				"""));

		assertThat(contar("documento_loja")).isEqualTo(1);
		assertThat(contar("trecho_documento")).isEqualTo(2);
		assertThat(resumo.titulo()).isEqualTo("Entregas");
		assertThat(resumo.origem()).isEqualTo(OrigemDocumento.TEXTO);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM trecho_documento WHERE metadata ->> 'documentoId' = ?",
				Integer.class, resumo.id().toString())).isEqualTo(2);
	}

	@Test
	@DisplayName("T32 listar devolve o documento mais recente primeiro")
	void deveListarOMaisRecentePrimeiro_quandoHaDoisCadastros() {
		DocumentoResumo antigo = service.cadastrar(empresaA, texto("Antigo", "# Frete\nEntrega em 3 dias."));
		DocumentoResumo recente = service.cadastrar(empresaA, texto("Recente", "# Troca\nTroca em 7 dias."));

		List<DocumentoResumo> documentos = service.listar(empresaA);

		assertThat(documentos).extracting(DocumentoResumo::id).containsExactly(recente.id(), antigo.id());
		assertThat(documentos.get(0).criadoEm()).isAfter(documentos.get(1).criadoEm());
	}

	@Test
	@DisplayName("T33 falha do embedding desfaz o documento e os trechos na mesma transação")
	void deveDesfazerTudo_quandoEmbeddingFalha() {
		embedding.falharNaProxima();

		assertThatThrownBy(() -> service.cadastrar(empresaA, texto("Entregas", "# Frete\nEntrega em 3 dias.")))
				.isInstanceOf(FalhaEmbeddingException.class);

		assertThat(contar("documento_loja")).isZero();
		assertThat(contar("trecho_documento")).isZero();
	}

	@Test
	@DisplayName("T34 apagar remove o documento e os trechos, e não toca nos documentos de outra empresa")
	void deveRemoverDocumentoETrechos_quandoApagar() {
		DocumentoResumo deA = service.cadastrar(empresaA, texto("Entregas", "# Frete\nEntrega em 3 dias."));
		DocumentoResumo deB = service.cadastrar(empresaB, texto("Entregas", "# Frete\nEntrega em 3 dias."));
		assertThat(service.buscar(empresaA, PERGUNTA)).hasSize(1);

		service.apagar(empresaA, deA.id());

		assertThat(service.listar(empresaA)).isEmpty();
		assertThat(service.buscar(empresaA, PERGUNTA)).isEmpty();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM trecho_documento WHERE metadata ->> 'documentoId' = ?",
				Integer.class, deA.id().toString())).isZero();
		assertThat(service.listar(empresaB)).extracting(DocumentoResumo::id).containsExactly(deB.id());
		assertThat(service.buscar(empresaB, PERGUNTA)).hasSize(1);
	}

	@Test
	@DisplayName("T34 apagar um documento de outra empresa não apaga nada")
	void deveManterTudo_quandoApagarDocumentoDeOutraEmpresa() {
		DocumentoResumo deB = service.cadastrar(empresaB, texto("Entregas", "# Frete\nEntrega em 3 dias."));

		assertThatThrownBy(() -> service.apagar(empresaA, deB.id())).isInstanceOf(DocumentoNaoEncontradoException.class);

		assertThat(contar("documento_loja")).isEqualTo(1);
		assertThat(contar("trecho_documento")).isEqualTo(1);
	}

	@Test
	@DisplayName("T36 buscar só devolve trechos da própria empresa")
	void deveDevolverSoOTrechoDaEmpresa_quandoDuasEmpresasTemOMesmoTrecho() {
		service.cadastrar(empresaA, texto("Entregas A", "# Frete\nEntrega em 3 dias."));
		service.cadastrar(empresaB, texto("Entregas B", "# Frete\nEntrega em 3 dias."));

		List<TrechoEncontrado> deA = service.buscar(empresaA, PERGUNTA);
		List<TrechoEncontrado> deB = service.buscar(empresaB, PERGUNTA);

		assertThat(deA).extracting(TrechoEncontrado::titulo).containsExactly("Entregas A");
		assertThat(deB).extracting(TrechoEncontrado::titulo).containsExactly("Entregas B");
	}

	@Test
	@DisplayName("T37 buscar devolve só os 4 trechos mais parecidos, do mais para o menos parecido")
	void deveDevolverOsQuatroMaisParecidos_quandoHaMaisTrechosQueOTopK() {
		registrar("m090", 0.9, "m085", 0.85, "m080", 0.8, "m075", 0.75, "m070", 0.7, "m065", 0.65, "m030", 0.3);
		// cadastrados fora de ordem de propósito: a ordem do resultado vem da similaridade, não da inserção
		service.cadastrar(empresaA, texto("Loja", """
				# Seção 1
				m065 detalhe

				# Seção 2
				m030 detalhe

				# Seção 3
				m085 detalhe

				# Seção 4
				m070 detalhe

				# Seção 5
				m090 detalhe

				# Seção 6
				m075 detalhe

				# Seção 7
				m080 detalhe
				"""));

		List<TrechoEncontrado> trechos = service.buscar(empresaA, PERGUNTA);

		assertThat(trechos).hasSize(4);
		assertThat(trechos.get(0).texto()).contains("m090");
		assertThat(trechos.get(1).texto()).contains("m085");
		assertThat(trechos.get(2).texto()).contains("m080");
		assertThat(trechos.get(3).texto()).contains("m075");
	}

	@Test
	@DisplayName("T37 buscar descarta os trechos abaixo do corte de similaridade mesmo com vaga no top-k")
	void deveDescartarOsAbaixoDoCorte_quandoHaMenosTrechosAcimaDoCorteQueOTopK() {
		registrar("m070", 0.7, "m055", 0.55, "m045", 0.45, "m030", 0.3);
		service.cadastrar(empresaA, texto("Loja", """
				# Seção 1
				m030 detalhe

				# Seção 2
				m055 detalhe

				# Seção 3
				m045 detalhe

				# Seção 4
				m070 detalhe
				"""));

		List<TrechoEncontrado> trechos = service.buscar(empresaA, PERGUNTA);

		assertThat(trechos).hasSize(2);
		assertThat(trechos.get(0).texto()).contains("m070");
		assertThat(trechos.get(1).texto()).contains("m055");
	}

	@Test
	@DisplayName("T38 a extensão vector fica no schema extensions e o operador <=> funciona sem qualificar")
	void deveUsarOperadorSemQualificar_quandoExtensaoEstaNoSchemaExtensions() {
		service.cadastrar(empresaA, texto("Entregas", "# Frete\nEntrega em 3 dias."));

		String schema = jdbc.queryForObject(
				"SELECT extnamespace::regnamespace::text FROM pg_extension WHERE extname = 'vector'", String.class);
		Double distancia = jdbc.queryForObject("SELECT min(embedding <=> embedding) FROM trecho_documento", Double.class);

		assertThat(schema).isEqualTo("extensions");
		assertThat(distancia).isZero();
	}

	@Test
	@DisplayName("BH20 migration e coluna gerada: o cadastro preenche busca_texto, unaccent fica em extensions e a configuração existe")
	void deveGerarBuscaTexto_quandoCadastrarDocumento() {
		service.cadastrar(empresaA, texto("Entregas", "# Frete\nEntrega em 3 dias."));

		Integer comBuscaTexto = jdbc.queryForObject(
				"SELECT count(*) FROM trecho_documento WHERE busca_texto IS NOT NULL", Integer.class);
		String schemaUnaccent = jdbc.queryForObject(
				"SELECT extnamespace::regnamespace::text FROM pg_extension WHERE extname = 'unaccent'", String.class);
		Integer configuracoes = jdbc.queryForObject(
				"SELECT count(*) FROM pg_ts_config WHERE cfgname = 'portugues_sem_acento'", Integer.class);
		Boolean achaPeloRadical = jdbc.queryForObject(
				"SELECT busca_texto @@ to_tsquery('portugues_sem_acento', 'fret') FROM trecho_documento", Boolean.class);

		assertThat(comBuscaTexto).isEqualTo(1);
		assertThat(schemaUnaccent).isEqualTo("extensions");
		assertThat(configuracoes).isEqualTo(1);
		assertThat(achaPeloRadical).isTrue();
	}

	private int contar(String tabela) {
		return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class);
	}

	private void registrar(Object... marcasECossenos) {
		for (int i = 0; i < marcasECossenos.length; i += 2) {
			embedding.registrar((String) marcasECossenos[i], (double) marcasECossenos[i + 1]);
		}
	}

	private static NovoDocumento texto(String titulo, String conteudo) {
		return new NovoDocumento(titulo, conteudo, OrigemDocumento.TEXTO);
	}
}
