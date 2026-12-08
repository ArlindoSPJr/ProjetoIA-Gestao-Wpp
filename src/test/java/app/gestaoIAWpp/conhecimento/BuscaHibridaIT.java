package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Candidatos da busca híbrida (vetorial + lexical + RRF) contra um Postgres real. Com {@code candidatos = 1} cada lista
 * só devolve o primeiro colocado, então o trecho do caso (cosseno 0,2) só chega aos candidatos pela lista lexical: o
 * trecho "âncora" (cosseno 0,9) ocupa a única vaga vetorial. O embedding é falso, nenhum teste chama a Voyage.
 */
@SpringBootTest(properties = "conhecimento.busca.candidatos=1")
@Import(TestcontainersConfiguration.class)
class BuscaHibridaIT {

	private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
	private static final String ANCORA = "mAncora";
	private static final String CASO = "mCaso";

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

	private UUID empresa;

	@BeforeEach
	void prepara() {
		embedding.reiniciar();
		embedding.registrar(ANCORA, 0.9);
		embedding.registrar(CASO, 0.2);
		empresa = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
	}

	@AfterEach
	void limpa() {
		jdbc.update("DELETE FROM trecho_documento");
		jdbc.update("DELETE FROM documento_loja");
	}

	@Test
	@DisplayName("BH13 a pergunta sem acento traz como candidato o trecho escrito com acento")
	void deveSerCandidatoLexical_quandoPerguntaTemOTermoSemAcento() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Roupas
				mCaso vendemos calça jeans.
				""");

		List<Document> candidatos = service.candidatos(empresa, "calca");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains(ANCORA),
				texto -> assertThat(texto).contains(CASO).contains("calça"));
	}

	@Test
	@DisplayName("BH14 a pergunta no infinitivo traz como candidato o trecho com o termo no plural, pelo radical")
	void deveSerCandidatoLexical_quandoPerguntaTemOMesmoRadicalDoTrecho() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Política
				mCaso aceitamos trocas em até 7 dias.
				""");

		List<Document> candidatos = service.candidatos(empresa, "trocar");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains(ANCORA),
				texto -> assertThat(texto).contains(CASO).contains("trocas"));
	}

	@Test
	@DisplayName("BH15 pontuação e operadores da pergunta não viram sintaxe de busca e basta um dos termos para casar")
	void deveSerCandidatoLexical_quandoPerguntaTemPontuacaoEBastaUmTermo() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Promoções
				mCaso aceitamos cupom na compra.
				""");

		List<Document> candidatos = service.candidatos(empresa, "prazo, entrega & cupom!");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains(ANCORA),
				texto -> assertThat(texto).contains(CASO).contains("cupom"));
	}

	@Test
	@DisplayName("BH16 pergunta só com stopwords não dá erro e devolve só o candidato vetorial")
	void deveTerSoCandidatosVetoriais_quandoPerguntaSoTemStopwords() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Roupas
				mCaso vendemos calça jeans.
				""");

		List<Document> candidatos = service.candidatos(empresa, "o que é isso");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains(ANCORA));
	}

	@Test
	@DisplayName("BH17 o termo no título da seção pesa mais que o termo só no conteúdo, mesmo repetido")
	void deveColocarAntesOTrechoComTermoNaSecao_quandoTermoEstaNaSecaoEOutroSoNoConteudo() {
		embedding.registrar("mX", 0.2);
		embedding.registrar("mY", 0.2);
		embedding.registrar("mZ", 0.9);
		cadastrar("""
				# Cupom
				mX informações sobre descontos.

				# Geral
				mY o cupom vale, o cupom acumula e o cupom não expira.

				# Outros
				mZ informações gerais da loja.
				""");

		List<Document> candidatos = service.candidatos(empresa, "cupom");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains("mZ"),
				texto -> assertThat(texto).contains("Loja > Cupom"));
	}

	private void cadastrar(String conteudo) {
		service.cadastrar(empresa, new NovoDocumento("Loja", conteudo, OrigemDocumento.TEXTO));
	}
}
