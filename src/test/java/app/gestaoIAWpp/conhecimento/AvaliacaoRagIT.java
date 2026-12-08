package app.gestaoIAWpp.conhecimento;

import static org.junit.jupiter.api.Assertions.fail;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Conjunto;
import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Documento;
import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Pergunta;
import app.gestaoIAWpp.conhecimento.AvaliacaoMedicao.Medicao;
import app.gestaoIAWpp.conhecimento.AvaliacaoRelatorio.Linha;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Runner da avaliação da busca da base de conhecimento (RA03 a RA06). Roda sob demanda, com a Voyage real e o
 * Postgres do Testcontainers; a tag {@code avaliacao-rag} o tira do {@code verify} e do CI. Escreve o relatório em
 * {@code docs/avaliacao/resultados/AAAA-MM-DD-antes.md} e só depois falha se houve vazamento entre lojas (RA04).
 */
@Tag("avaliacao-rag")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AvaliacaoRagIT {

	private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
	private static final String DOCUMENTO_OUTRA_LOJA = "12345678000195";
	private static final String ROTULO = "antes";
	private static final String NOME_DA_BUSCA = "vetorial (hoje)";
	private static final Path DIRETORIO_DE_RESULTADOS = Path.of("docs", "avaliacao", "resultados");
	private static final int CARACTERES_POR_TOKEN = 4;
	/** Respiro entre chamadas à Voyage, fora do trecho cronometrado, para não estourar o limite de requisições por minuto. */
	private static final Duration PAUSA_ENTRE_CHAMADAS = Duration.ofSeconds(1);

	@Autowired
	ConhecimentoService service;

	@Autowired
	ConhecimentoProperties propriedades;

	@Autowired
	Environment ambiente;

	@Autowired
	JdbcTemplate jdbc;

	@Value("${conhecimento.embedding.api-key:}")
	String chaveDaVoyage;

	@AfterEach
	void limpa() {
		jdbc.update("DELETE FROM trecho_documento");
		jdbc.update("DELETE FROM documento_loja");
		jdbc.update("DELETE FROM empresa WHERE documento = ?", DOCUMENTO_OUTRA_LOJA);
	}

	@Test
	void deveGravarResultadoAntes_quandoAvaliarABuscaVetorialDeHoje() {
		Conjunto conjunto = AvaliacaoConjunto.carregar();
		AvaliacaoConjunto.validar(conjunto, propriedades.trecho().maxCaracteres());
		exigirChaveDaVoyage();

		UUID lojaDemo = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
		UUID outraLoja = jdbc.queryForObject("""
				INSERT INTO empresa (razao_social, nome_fantasia, documento)
				VALUES ('Outra Loja LTDA', 'Outra Loja', ?) RETURNING id
				""", UUID.class, DOCUMENTO_OUTRA_LOJA);
		cadastrar(lojaDemo, conjunto.lojaDemo());
		cadastrar(outraLoja, conjunto.outraLoja());

		List<Medicao> medicoes = conjunto.perguntas().stream().map(pergunta -> medir(lojaDemo, pergunta)).toList();

		Set<String> titulosDaOutraLoja = conjunto.titulosDaOutraLoja();
		AvaliacaoRelatorio.gravar(DIRETORIO_DE_RESULTADOS, LocalDate.now(), ROTULO, configuracao(),
				List.of(new Linha(NOME_DA_BUSCA, medicoes)), titulosDaOutraLoja);

		falharSeHouveVazamento(medicoes, titulosDaOutraLoja);
	}

	private void exigirChaveDaVoyage() {
		if (chaveDaVoyage == null || chaveDaVoyage.isBlank()) {
			fail("VOYAGE_API_KEY ausente: defina no .env da raiz; a avaliação usa a Voyage real");
		}
	}

	private void cadastrar(UUID empresa, List<Documento> documentos) {
		for (Documento documento : documentos) {
			service.cadastrar(empresa, new NovoDocumento(documento.titulo(), documento.texto(), OrigemDocumento.TEXTO));
			respirar();
		}
	}

	private Medicao medir(UUID empresa, Pergunta pergunta) {
		long inicio = System.nanoTime();
		List<TrechoEncontrado> devolvidos = service.buscar(empresa, pergunta.pergunta());
		long nanos = System.nanoTime() - inicio;
		respirar();
		int tokens = (int) Math.ceil((double) pergunta.pergunta().length() / CARACTERES_POR_TOKEN);
		return new Medicao(pergunta, devolvidos, nanos, tokens);
	}

	private static void respirar() {
		LockSupport.parkNanos(PAUSA_ENTRE_CHAMADAS.toNanos());
	}

	/** Os parâmetros da busca de hoje, lidos como o Spring os lê; só descrevem a execução no relatório. */
	private Map<String, String> configuracao() {
		Map<String, String> configuracao = new LinkedHashMap<>();
		configuracao.put("Modelo de embedding", propriedades.embedding().modelo());
		configuracao.put("Top-k", ambiente.getProperty("conhecimento.busca.top-k", "4"));
		configuracao.put("Cosseno mínimo", ambiente.getProperty("conhecimento.busca.similaridade-minima", "0.5"));
		ConhecimentoProperties.Embedding embedding = propriedades.embedding();
		configuracao.put("Retentativas do embedding", embedding.retentativas() + " (espera inicial " + embedding.esperaInicial()
				+ ", x3 a cada tentativa); a latência inclui essas esperas");
		configuracao.put("Timeouts do embedding", "conexão " + embedding.timeoutConexao() + ", leitura " + embedding.timeoutLeitura());
		configuracao.put("Pausa entre chamadas", PAUSA_ENTRE_CHAMADAS + ", fora da medição de latência");
		return configuracao;
	}

	private void falharSeHouveVazamento(List<Medicao> medicoes, Set<String> titulosDaOutraLoja) {
		List<String> perguntas = medicoes.stream()
				.filter(medicao -> medicao.vazou(titulosDaOutraLoja))
				.map(medicao -> medicao.pergunta().pergunta())
				.toList();
		if (!perguntas.isEmpty()) {
			fail("Vazamento entre lojas (RA04) em " + perguntas.size() + " pergunta(s): \"" + String.join("\"; \"", perguntas)
					+ "\". O relatório foi gravado em " + DIRETORIO_DE_RESULTADOS + ".");
		}
	}
}
