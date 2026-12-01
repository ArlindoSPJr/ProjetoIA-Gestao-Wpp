package app.gestaoIAWpp.conhecimento;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * {@link EmbeddingModel} dos testes de integração: nenhum teste chama a Voyage. O vetor de um texto vem da primeira
 * marca registrada que o texto contém; sem marca, devolve o vetor padrão {@code [1, 0, 0, ...]}, o mesmo da
 * pergunta, então o cosseno com ele é 1. {@link #vetorComSimilaridade(double)} monta vetores com cosseno conhecido
 * em relação à pergunta.
 */
class EmbeddingModelFalso implements EmbeddingModel {

	static final int DIMENSOES = 1024;

	private final Map<String, float[]> vetoresPorMarca = new LinkedHashMap<>();
	private boolean falharNaProxima;

	/** Vetor unitário [cos, sqrt(1 - cos²), 0, ...]: o cosseno com a pergunta [1, 0, 0, ...] é exatamente {@code cosseno}. */
	static float[] vetorComSimilaridade(double cosseno) {
		float[] vetor = new float[DIMENSOES];
		vetor[0] = (float) cosseno;
		vetor[1] = (float) Math.sqrt(1 - cosseno * cosseno);
		return vetor;
	}

	/** Os textos que contêm a marca passam a ter o vetor com o cosseno dado em relação à pergunta. */
	void registrar(String marca, double cosseno) {
		vetoresPorMarca.put(marca, vetorComSimilaridade(cosseno));
	}

	/** A próxima chamada de embedding lança {@link FalhaEmbeddingException}; as seguintes voltam ao normal. */
	void falharNaProxima() {
		falharNaProxima = true;
	}

	/** Esquece as marcas e a falha pendente; cada teste começa limpo. */
	void reiniciar() {
		vetoresPorMarca.clear();
		falharNaProxima = false;
	}

	@Override
	public EmbeddingResponse call(EmbeddingRequest request) {
		if (falharNaProxima) {
			falharNaProxima = false;
			throw new FalhaEmbeddingException("Falha simulada do embedding");
		}
		List<String> textos = request.getInstructions();
		return new EmbeddingResponse(IntStream.range(0, textos.size())
				.mapToObj(i -> new Embedding(vetorDe(textos.get(i)), i))
				.toList());
	}

	@Override
	public float[] embed(Document documento) {
		return vetorDe(documento.getText());
	}

	@Override
	public int dimensions() {
		return DIMENSOES;
	}

	private float[] vetorDe(String texto) {
		return vetoresPorMarca.entrySet().stream()
				.filter(marca -> texto.contains(marca.getKey()))
				.map(Map.Entry::getValue)
				.findFirst()
				.orElseGet(() -> vetorComSimilaridade(1));
	}
}
