package app.gestaoIAWpp.conhecimento;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conjunto de dados da avaliação da busca (RA01): os documentos da Loja Demo (que entram na base e dos quais saem
 * os trechos esperados), os de uma segunda loja (que só entram na base para provar que não vazam para a Loja Demo)
 * e as perguntas rotuladas. Carrega do classpath {@code avaliacao-rag/} e valida que cada rótulo aponta para um
 * trecho que o {@link DivisorDeTrechos} de fato gera.
 */
final class AvaliacaoConjunto {

	static final List<String> CATEGORIAS = List.of("parafrase", "termo-exato", "mista", "sem-resposta");
	static final String SEM_RESPOSTA = "sem-resposta";

	private static final String RAIZ = "classpath:avaliacao-rag/";
	private static final String PREFIXO_TITULO = "# ";
	private static final int MIN_DOCUMENTOS_LOJA_DEMO = 6;
	private static final int MAX_DOCUMENTOS_LOJA_DEMO = 8;
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private AvaliacaoConjunto() {
	}

	record Esperado(String titulo, String secao) {
	}

	record Pergunta(String pergunta, String categoria, List<Esperado> esperados) {

		Pergunta {
			esperados = esperados == null ? List.of() : List.copyOf(esperados);
		}

		boolean temResposta() {
			return !esperados.isEmpty();
		}
	}

	record Documento(String titulo, String texto) {
	}

	record Conjunto(List<Documento> lojaDemo, List<Documento> outraLoja, List<Pergunta> perguntas) {

		Set<String> titulosDaOutraLoja() {
			return outraLoja.stream().map(Documento::titulo).collect(Collectors.toSet());
		}

		Set<String> titulosDaLojaDemo() {
			return lojaDemo.stream().map(Documento::titulo).collect(Collectors.toSet());
		}
	}

	static Conjunto carregar() {
		return new Conjunto(
				lerDocumentos("loja-demo"), lerDocumentos("outra-loja"), lerPerguntas());
	}

	static void validar(Conjunto conjunto, int maxCaracteresTrecho) {
		List<String> problemas = new ArrayList<>();
		validarQuantidadeDeDocumentos(conjunto, problemas);
		validarPerguntas(conjunto.perguntas(), problemas);
		validarCategoriasPresentes(conjunto.perguntas(), problemas);
		validarEsperadosExistem(conjunto, maxCaracteresTrecho, problemas);
		validarTitulosDistintos(conjunto, problemas);
		if (!problemas.isEmpty()) {
			throw new IllegalStateException(
					"Conjunto de avaliação inválido (" + problemas.size() + " problema(s)):\n- "
							+ String.join("\n- ", problemas));
		}
	}

	private static void validarQuantidadeDeDocumentos(Conjunto conjunto, List<String> problemas) {
		int lojaDemo = conjunto.lojaDemo().size();
		if (lojaDemo < MIN_DOCUMENTOS_LOJA_DEMO || lojaDemo > MAX_DOCUMENTOS_LOJA_DEMO) {
			problemas.add("A Loja Demo deve ter de " + MIN_DOCUMENTOS_LOJA_DEMO + " a " + MAX_DOCUMENTOS_LOJA_DEMO
					+ " documentos, mas tem " + lojaDemo + ".");
		}
		if (conjunto.outraLoja().isEmpty()) {
			problemas.add("A outra loja deve ter ao menos 1 documento.");
		}
	}

	private static void validarPerguntas(List<Pergunta> perguntas, List<String> problemas) {
		Set<String> vistas = new HashSet<>();
		for (Pergunta pergunta : perguntas) {
			String texto = pergunta.pergunta() == null ? "" : pergunta.pergunta().strip();
			if (texto.isEmpty()) {
				problemas.add("Pergunta em branco (categoria " + pergunta.categoria() + ").");
			} else if (!vistas.add(texto)) {
				problemas.add("Pergunta repetida: \"" + texto + "\".");
			}
			validarCategoria(pergunta, texto, problemas);
		}
	}

	private static void validarCategoria(Pergunta pergunta, String texto, List<String> problemas) {
		if (pergunta.categoria() == null || !CATEGORIAS.contains(pergunta.categoria())) {
			problemas.add("Categoria inválida \"" + pergunta.categoria() + "\" na pergunta \"" + texto + "\".");
			return;
		}
		boolean semResposta = SEM_RESPOSTA.equals(pergunta.categoria());
		if (semResposta && pergunta.temResposta()) {
			problemas.add("Pergunta sem-resposta não pode ter esperados: \"" + texto + "\".");
		} else if (!semResposta && !pergunta.temResposta()) {
			problemas.add("Pergunta " + pergunta.categoria() + " precisa de ao menos um esperado: \"" + texto + "\".");
		}
	}

	private static void validarCategoriasPresentes(List<Pergunta> perguntas, List<String> problemas) {
		Set<String> presentes = perguntas.stream().map(Pergunta::categoria).collect(Collectors.toSet());
		for (String categoria : CATEGORIAS) {
			if (!presentes.contains(categoria)) {
				problemas.add("Nenhuma pergunta na categoria " + categoria + ".");
			}
		}
	}

	private static void validarEsperadosExistem(Conjunto conjunto, int max, List<String> problemas) {
		Map<String, Set<String>> secoesPorTitulo = secoesPorTitulo(conjunto.lojaDemo(), max);
		for (Pergunta pergunta : conjunto.perguntas()) {
			for (Esperado esperado : pergunta.esperados()) {
				String problema = problemaDoEsperado(esperado, secoesPorTitulo);
				if (problema != null) {
					problemas.add(problema + " Pergunta: \"" + pergunta.pergunta() + "\".");
				}
			}
		}
	}

	private static String problemaDoEsperado(Esperado esperado, Map<String, Set<String>> secoesPorTitulo) {
		Set<String> secoes = secoesPorTitulo.get(esperado.titulo());
		if (secoes == null) {
			return "Esperado com título inexistente na Loja Demo: \"" + esperado.titulo() + "\".";
		}
		if (!secoes.contains(esperado.secao())) {
			return "Esperado com seção inexistente: \"" + esperado.titulo() + "\" / \"" + esperado.secao() + "\".";
		}
		return null;
	}

	private static Map<String, Set<String>> secoesPorTitulo(List<Documento> documentos, int max) {
		DivisorDeTrechos divisor = new DivisorDeTrechos();
		Map<String, Set<String>> secoes = new HashMap<>();
		for (Documento documento : documentos) {
			Set<String> doDocumento = divisor.dividir(documento.titulo(), documento.texto(), max).stream()
					.map(TrechoDividido::secao)
					.collect(Collectors.toSet());
			secoes.computeIfAbsent(documento.titulo(), titulo -> new HashSet<>()).addAll(doDocumento);
		}
		return secoes;
	}

	private static void validarTitulosDistintos(Conjunto conjunto, List<String> problemas) {
		Set<String> cruzados = new HashSet<>(conjunto.titulosDaLojaDemo());
		cruzados.retainAll(conjunto.titulosDaOutraLoja());
		if (!cruzados.isEmpty()) {
			problemas.add("Títulos repetidos entre a Loja Demo e a outra loja: " + cruzados + ".");
		}
	}

	private static List<Documento> lerDocumentos(String pasta) {
		try {
			Resource[] recursos = new PathMatchingResourcePatternResolver().getResources(RAIZ + pasta + "/*.md");
			return Arrays.stream(recursos)
					.sorted(Comparator.comparing(Resource::getFilename))
					.map(AvaliacaoConjunto::lerDocumento)
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException("Falha ao listar os documentos de " + pasta, e);
		}
	}

	private static Documento lerDocumento(Resource recurso) {
		String conteudo = lerTexto(recurso).replace("\r\n", "\n");
		int fimDaPrimeiraLinha = conteudo.indexOf('\n');
		String primeiraLinha = fimDaPrimeiraLinha < 0 ? conteudo : conteudo.substring(0, fimDaPrimeiraLinha);
		if (!primeiraLinha.startsWith(PREFIXO_TITULO)) {
			throw new IllegalStateException(
					"A primeira linha de " + recurso.getFilename() + " deve ser '# Título'.");
		}
		String texto = fimDaPrimeiraLinha < 0 ? "" : conteudo.substring(fimDaPrimeiraLinha + 1).strip();
		return new Documento(primeiraLinha.substring(PREFIXO_TITULO.length()).strip(), texto);
	}

	private static List<Pergunta> lerPerguntas() {
		Resource recurso = new PathMatchingResourcePatternResolver().getResource(RAIZ + "perguntas.json");
		try (InputStream entrada = recurso.getInputStream()) {
			return List.of(MAPPER.readValue(entrada, Pergunta[].class));
		} catch (IOException e) {
			throw new UncheckedIOException("Falha ao ler perguntas.json", e);
		}
	}

	private static String lerTexto(Resource recurso) {
		try (InputStream entrada = recurso.getInputStream()) {
			return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Falha ao ler " + recurso.getFilename(), e);
		}
	}
}
