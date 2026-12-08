package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Esperado;
import app.gestaoIAWpp.conhecimento.AvaliacaoMedicao.Medicao;
import app.gestaoIAWpp.conhecimento.AvaliacaoMedicao.Metricas;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Relatório Markdown da avaliação (RA05): configuração, tabela geral, a mesma tabela por categoria e o detalhe por
 * pergunta. Sem teste automatizado de propósito (spec D15): o detalhe por pergunta permite conferir os números à mão.
 */
final class AvaliacaoRelatorio {

	private static final String NAO_SE_APLICA = "n/a";
	private static final String SEM_ITENS = "—";
	private static final String CABECALHO_TABELA = """
			| Busca | Hit@1 | Recall@4 | MRR | Falso "não sei" | Rejeição correta | Vazamento | p50 | p95 | Tokens/pergunta |
			|---|---|---|---|---|---|---|---|---|---|
			""";

	private AvaliacaoRelatorio() {
	}

	/** Uma linha das tabelas: o nome da busca avaliada e o que ela devolveu para cada pergunta. */
	record Linha(String nome, List<Medicao> medicoes) {
	}

	/** Grava {@code <diretorio>/AAAA-MM-DD-<rotulo>.md} (cria o diretório; sobrescreve o arquivo do mesmo dia). */
	static Path gravar(Path diretorio, LocalDate data, String rotulo, Map<String, String> configuracao,
			List<Linha> linhas, Set<String> titulosDaOutraLoja) {
		String conteudo = montar(data, rotulo, configuracao, linhas, titulosDaOutraLoja);
		Path arquivo = diretorio.resolve(data + "-" + rotulo + ".md");
		try {
			Files.createDirectories(diretorio);
			Files.writeString(arquivo, conteudo, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Falha ao gravar o relatório " + arquivo, e);
		}
		return arquivo;
	}

	static String montar(LocalDate data, String rotulo, Map<String, String> configuracao, List<Linha> linhas,
			Set<String> titulosDaOutraLoja) {
		StringBuilder texto = new StringBuilder();
		texto.append("# Avaliação da busca: ").append(rotulo).append("\n\nData: ").append(data).append("\n\n");
		secaoConfiguracao(texto, configuracao);
		secaoGeral(texto, linhas, titulosDaOutraLoja);
		secaoPorCategoria(texto, linhas, titulosDaOutraLoja);
		secaoDetalhe(texto, linhas, titulosDaOutraLoja);
		return texto.toString();
	}

	private static void secaoConfiguracao(StringBuilder texto, Map<String, String> configuracao) {
		texto.append("## Configuração\n\n| Parâmetro | Valor |\n|---|---|\n");
		configuracao.forEach((chave, valor) ->
				texto.append("| ").append(celula(chave)).append(" | ").append(celula(valor)).append(" |\n"));
		texto.append('\n');
	}

	private static void secaoGeral(StringBuilder texto, List<Linha> linhas, Set<String> titulosDaOutraLoja) {
		texto.append("## Geral").append(quantidade(linhas, null)).append("\n\n");
		tabela(texto, linhas, titulosDaOutraLoja, null);
	}

	private static void secaoPorCategoria(StringBuilder texto, List<Linha> linhas, Set<String> titulosDaOutraLoja) {
		for (String categoria : AvaliacaoConjunto.CATEGORIAS) {
			texto.append("## Categoria ").append(categoria).append(quantidade(linhas, categoria)).append("\n\n");
			tabela(texto, linhas, titulosDaOutraLoja, categoria);
		}
	}

	/** Sufixo do título com o número de perguntas (da primeira busca; todas respondem as mesmas perguntas). */
	private static String quantidade(List<Linha> linhas, String categoria) {
		if (linhas.isEmpty()) {
			return "";
		}
		List<Medicao> medicoes = linhas.get(0).medicoes();
		int total = categoria == null ? medicoes.size() : AvaliacaoMedicao.daCategoria(medicoes, categoria).size();
		return " (" + total + (total == 1 ? " pergunta)" : " perguntas)");
	}

	/** Tabela de métricas, uma linha por busca; com {@code categoria} nula usa todas as medições. */
	private static void tabela(StringBuilder texto, List<Linha> linhas, Set<String> titulosDaOutraLoja,
			String categoria) {
		texto.append(CABECALHO_TABELA);
		for (Linha linha : linhas) {
			List<Medicao> medicoes = categoria == null
					? linha.medicoes()
					: AvaliacaoMedicao.daCategoria(linha.medicoes(), categoria);
			texto.append(linhaDeMetricas(linha.nome(), Metricas.calcular(medicoes, titulosDaOutraLoja)));
		}
		texto.append('\n');
	}

	private static String linhaDeMetricas(String nome, Metricas m) {
		return "| " + celula(nome)
				+ " | " + percentual(m.hitAt1())
				+ " | " + percentual(m.recallAt4())
				+ " | " + decimal(m.mrr(), 3)
				+ " | " + percentual(m.falsoNaoSei())
				+ " | " + percentual(m.rejeicaoCorreta())
				+ " | " + m.vazamentos()
				+ " | " + m.p50Ms() + " ms"
				+ " | " + m.p95Ms() + " ms"
				+ " | " + decimal(m.tokensPorPergunta(), 1)
				+ " |\n";
	}

	private static void secaoDetalhe(StringBuilder texto, List<Linha> linhas, Set<String> titulosDaOutraLoja) {
		for (Linha linha : linhas) {
			texto.append("## Detalhe por pergunta: ").append(linha.nome()).append("\n\n")
					.append("| # | Pergunta | Categoria | Esperados | Devolvidos | Posição do 1º esperado | Tempo (ms) |\n")
					.append("|---|---|---|---|---|---|---|\n");
			List<Medicao> medicoes = linha.medicoes();
			for (int i = 0; i < medicoes.size(); i++) {
				texto.append(linhaDeDetalhe(i + 1, medicoes.get(i), titulosDaOutraLoja));
			}
			texto.append('\n');
		}
	}

	private static String linhaDeDetalhe(int numero, Medicao medicao, Set<String> titulosDaOutraLoja) {
		int posicao = medicao.posicaoDoPrimeiroEsperado();
		return "| " + numero
				+ " | " + celula(medicao.pergunta().pergunta())
				+ " | " + celula(medicao.pergunta().categoria())
				+ " | " + celula(esperados(medicao))
				+ " | " + celula(devolvidos(medicao, titulosDaOutraLoja))
				+ " | " + (posicao == 0 ? SEM_ITENS : String.valueOf(posicao))
				+ " | " + decimal(medicao.nanos() / 1_000_000.0, 0)
				+ " |\n";
	}

	private static String esperados(Medicao medicao) {
		List<String> itens = new ArrayList<>();
		for (Esperado esperado : medicao.pergunta().esperados()) {
			itens.add(esperado.titulo() + " > " + esperado.secao());
		}
		return itens.isEmpty() ? SEM_ITENS : String.join("<br>", itens);
	}

	private static String devolvidos(Medicao medicao, Set<String> titulosDaOutraLoja) {
		List<String> itens = new ArrayList<>();
		for (int i = 0; i < medicao.devolvidos().size(); i++) {
			TrechoEncontrado trecho = medicao.devolvidos().get(i);
			String marca = titulosDaOutraLoja.contains(trecho.titulo()) ? " (VAZAMENTO: outra loja)" : "";
			itens.add((i + 1) + ". " + trecho.titulo() + " > " + trecho.secao() + marca);
		}
		return itens.isEmpty() ? SEM_ITENS : String.join("<br>", itens);
	}

	private static String percentual(Double fracao) {
		return fracao == null ? NAO_SE_APLICA : String.format(Locale.ROOT, "%.1f%%", fracao * 100);
	}

	private static String decimal(Double valor, int casas) {
		return valor == null ? NAO_SE_APLICA : String.format(Locale.ROOT, "%." + casas + "f", valor);
	}

	/** Texto seguro para uma célula de tabela Markdown: sem {@code |} solto e sem quebra de linha. */
	private static String celula(String valor) {
		return valor.replace("|", "\\|").replace("\r", " ").replace("\n", " ");
	}
}
