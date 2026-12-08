package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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

	// o mock é reiniciado depois de cada teste (MockReset.AFTER); nenhum teste chama a Voyage
	@MockitoBean
	VoyageReranker reranker;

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
				mCaso vendemos calça jeans conforme a política da loja.
				""");

		// "política" e "politica" só têm o mesmo radical depois do unaccent (calça e calca já coincidem sem ele)
		List<Document> candidatos = service.candidatos(empresa, "politica");

		assertThat(candidatos).extracting(Document::getText).satisfiesExactly(
				texto -> assertThat(texto).contains(ANCORA),
				texto -> assertThat(texto).contains(CASO).contains("política"));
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
	@DisplayName("BH16 pergunta só com stopwords acentuadas também não gera candidato lexical")
	void deveTerSoCandidatosVetoriais_quandoPerguntaSoTemStopwordsAcentuadas() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Roupas
				mCaso você não pode também ir até lá já.
				""");

		List<Document> candidatos = service.candidatos(empresa, "você não também só até já");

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

	@Test
	@DisplayName("BH12 o trecho com o termo exato, que só a lista lexical alcança, é devolvido quando o rerank o julga relevante")
	void deveDevolverOTrechoDoTermoExato_quandoSoOLadoLexicalOAlcanca() {
		cadastrar("""
				# Geral
				mAncora informações gerais da loja.

				# Promoção
				mCaso use o código VOLTA15 na volta às aulas.
				""");
		when(reranker.reordenar(anyString(), anyList())).thenAnswer(invocacao -> {
			List<String> textos = invocacao.getArgument(1);
			return IntStream.range(0, textos.size())
					.mapToObj(i -> new NotaRelevancia(i, textos.get(i).contains("VOLTA15") ? 0.9 : 0.1))
					.toList();
		});

		List<TrechoEncontrado> trechos = service.buscar(empresa, "Como funciona o código VOLTA15?");

		assertThat(trechos).hasSize(1);
		assertThat(trechos.get(0).texto()).contains("VOLTA15");
	}

	private void cadastrar(String conteudo) {
		service.cadastrar(empresa, new NovoDocumento("Loja", conteudo, OrigemDocumento.TEXTO));
	}
}
