package app.gestaoIAWpp.pedido;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Normaliza o endereço de entrega e aponta o que falta nele (RN03). Nunca lança por campo nulo. */
final class ValidadorDeEndereco {

	private static final int DIGITOS_DO_CEP = 8;
	private static final Set<String> SIGLAS_DE_UF = Set.of("AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA",
			"MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO");

	private ValidadorDeEndereco() {
	}

	/**
	 * Apara os campos, deixa o CEP só com dígitos, a UF em maiúsculas e o complemento em branco como {@code null}.
	 * Campo {@code null} continua {@code null}; campo obrigatório em branco continua em branco (quem aponta é
	 * {@link #pendencias}).
	 */
	static Endereco normalizar(Endereco endereco) {
		if (endereco == null) {
			return null;
		}
		return new Endereco(cepSoComDigitos(endereco.cep()), aparar(endereco.logradouro()),
				aparar(endereco.numero()), brancoComoNulo(endereco.complemento()), aparar(endereco.bairro()),
				aparar(endereco.cidade()), emMaiusculas(endereco.uf()));
	}

	/** Pendências do endereço já normalizado, na ordem: CEP, logradouro, número, bairro, cidade, UF. */
	static List<String> pendencias(Endereco normalizado) {
		List<String> pendencias = new ArrayList<>();
		if (!cepValido(normalizado.cep())) {
			pendencias.add("CEP inválido");
		}
		adicionarSeEmBranco(pendencias, normalizado.logradouro(), "logradouro");
		adicionarSeEmBranco(pendencias, normalizado.numero(), "número");
		adicionarSeEmBranco(pendencias, normalizado.bairro(), "bairro");
		adicionarSeEmBranco(pendencias, normalizado.cidade(), "cidade");
		if (!ufValida(normalizado.uf())) {
			pendencias.add("UF inválida");
		}
		return pendencias;
	}

	private static String aparar(String valor) {
		return valor == null ? null : valor.trim();
	}

	private static String brancoComoNulo(String valor) {
		String aparado = aparar(valor);
		return aparado == null || aparado.isEmpty() ? null : aparado;
	}

	private static String cepSoComDigitos(String cep) {
		return cep == null ? null : cep.replaceAll("\\D", "");
	}

	private static String emMaiusculas(String uf) {
		String aparada = aparar(uf);
		return aparada == null ? null : aparada.toUpperCase(Locale.ROOT);
	}

	private static boolean cepValido(String cep) {
		return cep != null && cep.length() == DIGITOS_DO_CEP;
	}

	private static boolean ufValida(String uf) {
		return uf != null && SIGLAS_DE_UF.contains(uf);
	}

	private static void adicionarSeEmBranco(List<String> pendencias, String valor, String nomeDoCampo) {
		if (valor == null || valor.isBlank()) {
			pendencias.add(nomeDoCampo);
		}
	}
}
