package app.gestaoIAWpp.pedido;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Endereço de entrega do pedido; {@code complemento} é o único campo opcional.
 *
 * <p>O construtor normaliza e nunca lança: apara os campos, deixa o CEP só com dígitos, a UF em maiúsculas e o
 * complemento em branco como {@code null}. Campo {@code null} continua {@code null}; campo obrigatório em branco
 * continua em branco, e quem aponta o que falta é {@link #pendencias()} (RN03), todas de uma vez (RN02).
 */
public record Endereco(String cep, String logradouro, String numero, String complemento, String bairro,
        String cidade, String uf) {

    private static final int DIGITOS_DO_CEP = 8;
    private static final Set<String> SIGLAS_DE_UF = Set.of("AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA",
            "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO");

    public Endereco {
        cep = cepSoComDigitos(cep);
        logradouro = aparar(logradouro);
        numero = aparar(numero);
        complemento = brancoComoNulo(complemento);
        bairro = aparar(bairro);
        cidade = aparar(cidade);
        uf = emMaiusculas(uf);
    }

    /** O que falta ou está inválido, na ordem: CEP, logradouro, número, bairro, cidade, UF. */
    List<String> pendencias() {
        List<String> pendencias = new ArrayList<>();
        if (!cepValido(cep)) {
            pendencias.add("CEP inválido");
        }
        adicionarSeEmBranco(pendencias, logradouro, "logradouro");
        adicionarSeEmBranco(pendencias, numero, "número");
        adicionarSeEmBranco(pendencias, bairro, "bairro");
        adicionarSeEmBranco(pendencias, cidade, "cidade");
        if (!ufValida(uf)) {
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
