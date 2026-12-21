package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * As regras de formato do formulário do produto (RN04 a RN06), sem tocar no banco. Devolve o formulário normalizado:
 * textos sem os espaços das pontas, descrição e SKU em branco como nulos, listas nunca nulas, {@code ativo} resolvido,
 * preço com 2 casas e cada valor da variante escrito como o texto do valor da opção. Violação = 400 com a primeira
 * regra violada. A categoria e o SKU dependem do banco e ficam no serviço.
 */
final class ValidacaoProduto {

    static final int MAXIMO_NOME = 120;
    static final int MAXIMO_DESCRICAO = 2_000;
    static final int MAXIMO_OPCOES = 3;
    static final int MAXIMO_VALORES = 20;
    static final int MAXIMO_TEXTO_DA_OPCAO = 30;
    static final int MAXIMO_VARIANTES = 100;
    static final int MAXIMO_SKU = 40;
    static final int ESTOQUE_MAXIMO = 99_999;
    private static final BigDecimal PRECO_MINIMO = new BigDecimal("0.01");
    private static final BigDecimal PRECO_MAXIMO = new BigDecimal("99999.99");

    private ValidacaoProduto() {
    }

    static ProdutoForm validar(ProdutoForm form) {
        String nome = texto(form.nome(), MAXIMO_NOME, "O nome do produto é obrigatório.",
                "O nome do produto deve ter até " + MAXIMO_NOME + " caracteres.");
        String descricao = descricao(form.descricao());
        List<OpcaoForm> opcoes = opcoes(form.opcoes());
        List<VarianteForm> variantes = variantes(form.variantes(), opcoes);
        boolean ativo = !Boolean.FALSE.equals(form.ativo());
        if (ativo && variantes.stream().noneMatch(v -> v.ativo())) {
            throw invalido("Um produto ativo precisa de pelo menos uma variante ativa.");
        }
        return new ProdutoForm(nome, descricao, form.categoriaId(), ativo, opcoes, variantes);
    }

    private static CadastroInvalidoException invalido(String mensagem) {
        return new CadastroInvalidoException(mensagem);
    }

    /** O texto sem os espaços das pontas; vazio ou acima do limite é 400 com a mensagem dada. */
    private static String texto(String bruto, int maximo, String quandoVazio, String quandoLongo) {
        String texto = bruto == null ? "" : bruto.trim();
        if (texto.isEmpty()) {
            throw invalido(quandoVazio);
        }
        if (texto.length() > maximo) {
            throw invalido(quandoLongo);
        }
        return texto;
    }

    private static String descricao(String bruta) {
        String texto = bruta == null ? "" : bruta.trim();
        if (texto.length() > MAXIMO_DESCRICAO) {
            throw invalido("A descrição deve ter até " + MAXIMO_DESCRICAO + " caracteres.");
        }
        return texto.isEmpty() ? null : texto;
    }

    private static List<OpcaoForm> opcoes(List<OpcaoForm> brutas) {
        List<OpcaoForm> opcoes = brutas == null ? List.of() : brutas;
        if (opcoes.size() > MAXIMO_OPCOES) {
            throw invalido("Um produto tem no máximo " + MAXIMO_OPCOES + " opções.");
        }
        List<OpcaoForm> validas = new ArrayList<>();
        Set<String> nomes = new HashSet<>();
        for (OpcaoForm bruta : opcoes) {
            OpcaoForm opcao = opcao(bruta);
            if (!nomes.add(Normalizacao.chave(opcao.nome()))) {
                throw invalido("A opção " + opcao.nome() + " está repetida.");
            }
            validas.add(opcao);
        }
        return validas;
    }

    private static OpcaoForm opcao(OpcaoForm bruta) {
        if (bruta == null) {
            throw invalido("Informe o nome da opção.");
        }
        String nome = texto(bruta.nome(), MAXIMO_TEXTO_DA_OPCAO, "Informe o nome da opção.",
                "O nome da opção deve ter até " + MAXIMO_TEXTO_DA_OPCAO + " caracteres.");
        List<String> brutos = bruta.valores() == null ? List.of() : bruta.valores();
        if (brutos.isEmpty()) {
            throw invalido("A opção " + nome + " precisa de pelo menos um valor.");
        }
        if (brutos.size() > MAXIMO_VALORES) {
            throw invalido("Cada opção tem no máximo " + MAXIMO_VALORES + " valores.");
        }
        List<String> valores = new ArrayList<>();
        Set<String> chaves = new HashSet<>();
        for (String bruto : brutos) {
            String valor = texto(bruto, MAXIMO_TEXTO_DA_OPCAO, "Informe o valor na opção " + nome + ".",
                    "O valor deve ter até " + MAXIMO_TEXTO_DA_OPCAO + " caracteres.");
            if (!chaves.add(Normalizacao.chave(valor))) {
                throw invalido("O valor " + valor + " está repetido na opção " + nome + ".");
            }
            valores.add(valor);
        }
        return new OpcaoForm(nome, valores);
    }

    private static List<VarianteForm> variantes(List<VarianteForm> brutas, List<OpcaoForm> opcoes) {
        List<VarianteForm> variantes = brutas == null ? List.of() : brutas;
        if (opcoes.isEmpty() && variantes.size() != 1) {
            throw invalido("Um produto sem opções tem uma única variante.");
        }
        if (variantes.size() > MAXIMO_VARIANTES) {
            throw invalido("Um produto tem no máximo " + MAXIMO_VARIANTES + " variantes.");
        }
        List<Map<String, String>> textosPorOpcao = opcoes.stream().map(ValidacaoProduto::textosPorChave).toList();
        List<VarianteForm> validas = new ArrayList<>();
        Set<List<String>> combinacoes = new HashSet<>();
        for (VarianteForm bruta : variantes) {
            VarianteForm variante = variante(bruta, opcoes, textosPorOpcao);
            if (!combinacoes.add(variante.valores())) {
                throw invalido("Há duas variantes com a mesma combinação: " + String.join(" · ", variante.valores())
                        + ".");
            }
            validas.add(variante);
        }
        return validas;
    }

    /** O texto de cada valor da opção pela sua forma normalizada, para a variante achar o valor em qualquer caixa. */
    private static Map<String, String> textosPorChave(OpcaoForm opcao) {
        Map<String, String> textos = new LinkedHashMap<>();
        opcao.valores().forEach(valor -> textos.put(Normalizacao.chave(valor), valor));
        return textos;
    }

    private static VarianteForm variante(VarianteForm bruta, List<OpcaoForm> opcoes, List<Map<String, String>> textos) {
        if (bruta == null) {
            throw invalido("Informe os dados da variante.");
        }
        List<String> valores = valoresDaVariante(bruta.valores(), opcoes, textos);
        BigDecimal preco = preco(bruta.preco());
        int estoque = estoque(bruta.estoque());
        String sku = sku(bruta.sku());
        return new VarianteForm(sku, preco, estoque, !Boolean.FALSE.equals(bruta.ativo()), valores);
    }

    private static List<String> valoresDaVariante(List<String> escolhidos, List<OpcaoForm> opcoes,
            List<Map<String, String>> textos) {
        List<String> brutos = escolhidos == null ? List.of() : escolhidos;
        if (brutos.size() != opcoes.size() || brutos.stream().anyMatch(Objects::isNull)) {
            throw invalido("Cada variante precisa de um valor de cada opção.");
        }
        List<String> valores = new ArrayList<>();
        for (int i = 0; i < brutos.size(); i++) {
            String texto = textos.get(i).get(Normalizacao.chave(brutos.get(i)));
            if (texto == null) {
                throw invalido("O valor " + brutos.get(i).trim() + " não existe na opção " + opcoes.get(i).nome() + ".");
            }
            valores.add(texto);
        }
        return valores;
    }

    private static BigDecimal preco(BigDecimal preco) {
        boolean valido = preco != null && preco.compareTo(PRECO_MINIMO) >= 0 && preco.compareTo(PRECO_MAXIMO) <= 0
                && preco.stripTrailingZeros().scale() <= 2;
        if (!valido) {
            throw invalido("O preço deve ficar entre R$ 0,01 e R$ 99.999,99, com até 2 casas.");
        }
        return preco.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static int estoque(Integer estoque) {
        if (estoque == null || estoque < 0 || estoque > ESTOQUE_MAXIMO) {
            throw invalido("O estoque deve ficar entre 0 e " + ESTOQUE_MAXIMO + ".");
        }
        return estoque;
    }

    private static String sku(String bruto) {
        String sku = bruto == null ? "" : bruto.trim();
        if (sku.length() > MAXIMO_SKU) {
            throw invalido("O SKU deve ter até " + MAXIMO_SKU + " caracteres.");
        }
        return sku.isEmpty() ? null : sku;
    }
}
