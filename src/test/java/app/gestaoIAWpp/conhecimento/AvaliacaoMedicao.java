package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Esperado;
import app.gestaoIAWpp.conhecimento.AvaliacaoConjunto.Pergunta;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Medição da busca (RA03): o que a busca devolveu para cada pergunta e as métricas calculadas sobre isso. Sem teste
 * automatizado de propósito (spec D15): o relatório traz o detalhe por pergunta para conferir qualquer número à mão.
 */
final class AvaliacaoMedicao {

	private static final double NANOS_POR_MS = 1_000_000.0;

	private AvaliacaoMedicao() {
	}

	/** O resultado de uma pergunta: o que voltou (em ordem), quanto demorou e a estimativa de tokens da consulta. */
	record Medicao(Pergunta pergunta, List<TrechoEncontrado> devolvidos, long nanos, int tokens) {

		Medicao {
			devolvidos = List.copyOf(devolvidos);
		}

		/** Posição (1-based) do primeiro trecho devolvido que é um esperado; 0 se nenhum é. */
		int posicaoDoPrimeiroEsperado() {
			for (int i = 0; i < devolvidos.size(); i++) {
				if (ehEsperado(devolvidos.get(i))) {
					return i + 1;
				}
			}
			return 0;
		}

		boolean listaVazia() {
			return devolvidos.isEmpty();
		}

		boolean vazou(Set<String> titulosDaOutraLoja) {
			return devolvidos.stream().anyMatch(trecho -> titulosDaOutraLoja.contains(trecho.titulo()));
		}

		private boolean ehEsperado(TrechoEncontrado trecho) {
			for (Esperado esperado : pergunta.esperados()) {
				if (esperado.titulo().equals(trecho.titulo()) && esperado.secao().equals(trecho.secao())) {
					return true;
				}
			}
			return false;
		}
	}

	/** As métricas de um grupo de medições. {@code null} é "n/a": o grupo não tem o denominador da métrica. */
	record Metricas(
			Double hitAt1,
			Double recallAt4,
			Double mrr,
			Double falsoNaoSei,
			Double rejeicaoCorreta,
			int vazamentos,
			long p50Ms,
			long p95Ms,
			double tokensPorPergunta) {

		static Metricas calcular(List<Medicao> medicoes, Set<String> titulosDaOutraLoja) {
			List<Medicao> comResposta = medicoes.stream().filter(m -> m.pergunta().temResposta()).toList();
			List<Medicao> semResposta = medicoes.stream()
					.filter(m -> AvaliacaoConjunto.SEM_RESPOSTA.equals(m.pergunta().categoria()))
					.toList();
			List<Long> nanos = medicoes.stream().map(Medicao::nanos).sorted().toList();
			return new Metricas(
					media(comResposta, m -> m.posicaoDoPrimeiroEsperado() == 1 ? 1 : 0),
					media(comResposta, m -> m.posicaoDoPrimeiroEsperado() > 0 ? 1 : 0),
					media(comResposta, m -> {
						int posicao = m.posicaoDoPrimeiroEsperado();
						return posicao == 0 ? 0 : 1.0 / posicao;
					}),
					proporcao(comResposta, Medicao::listaVazia),
					proporcao(semResposta, Medicao::listaVazia),
					(int) medicoes.stream().filter(m -> m.vazou(titulosDaOutraLoja)).count(),
					percentilEmMs(nanos, 0.50),
					percentilEmMs(nanos, 0.95),
					medicoes.stream().mapToInt(Medicao::tokens).average().orElse(0));
		}

		private static Double proporcao(List<Medicao> grupo, Predicate<Medicao> criterio) {
			return media(grupo, m -> criterio.test(m) ? 1 : 0);
		}

		private static Double media(List<Medicao> grupo, ToDoubleFunction<Medicao> valor) {
			if (grupo.isEmpty()) {
				return null;
			}
			return grupo.stream().mapToDouble(valor).average().orElse(0);
		}

		/** Percentil por posto mais próximo: o elemento de posição ceil(p·n) da lista ordenada, em milissegundos. */
		private static long percentilEmMs(List<Long> ordenadas, double percentil) {
			if (ordenadas.isEmpty()) {
				return 0;
			}
			int posto = (int) Math.ceil(percentil * ordenadas.size());
			long nanos = ordenadas.get(Math.max(posto, 1) - 1);
			return Math.round(nanos / NANOS_POR_MS);
		}
	}

	/** Lista de medições de uma categoria. */
	static List<Medicao> daCategoria(List<Medicao> medicoes, String categoria) {
		List<Medicao> filtradas = new ArrayList<>();
		for (Medicao medicao : medicoes) {
			if (categoria.equals(medicao.pergunta().categoria())) {
				filtradas.add(medicao);
			}
		}
		return filtradas;
	}
}
