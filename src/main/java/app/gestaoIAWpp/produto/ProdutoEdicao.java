package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * O estado desejado de um produto que já existe (RN07 a RN10). Traz o que o modal viu: {@code versao} (RN10), os ids
 * das opções, dos valores e das variantes existentes (id nulo = novo) e o {@code estoqueAnterior} de cada variante
 * existente (RN09). A variante ainda referencia o valor pelo texto, como no {@link ProdutoForm}. O que existe no banco e
 * não aparece aqui é excluído (RN08). Os campos são objetos para o serviço recusar com 400 o que faltou.
 */
public record ProdutoEdicao(Integer versao, String nome, String descricao, UUID categoriaId, Boolean ativo,
        List<OpcaoEdicao> opcoes, List<VarianteEdicao> variantes) {

    /** Lista que não veio no JSON vale vazia, como no criar; a validação recusa o que faltar. */
    public ProdutoEdicao {
        opcoes = opcoes == null ? List.of() : opcoes;
        variantes = variantes == null ? List.of() : variantes;
    }

    /** Uma opção, com os valores na ordem da posição. */
    public record OpcaoEdicao(UUID id, String nome, List<ValorEdicao> valores) {
        public OpcaoEdicao {
            valores = valores == null ? List.of() : valores;
        }
    }

    /** Um valor da opção; o texto novo de um valor existente é o renomear (RN07). */
    public record ValorEdicao(UUID id, String valor) {
    }

    /** Uma variante: {@code estoque} é o que o atendente quer; {@code estoqueAnterior}, o que o modal viu (RN09). */
    public record VarianteEdicao(UUID id, String sku, BigDecimal preco, Integer estoque, Integer estoqueAnterior,
            Boolean ativo, List<String> valores) {
    }

    /**
     * O mesmo produto como {@link ProdutoForm}, sem os ids, para a {@link ValidacaoProduto} do criar valer também aqui.
     * A validação mantém a ordem e o tamanho das listas, então quem a chama volta aos ids pelo índice.
     */
    ProdutoForm paraFormulario() {
        List<OpcaoForm> opcoesForm = opcoes.stream().map(ProdutoEdicao::paraOpcao).toList();
        List<VarianteForm> variantesForm = variantes.stream().map(ProdutoEdicao::paraVariante).toList();
        return new ProdutoForm(nome, descricao, categoriaId, ativo, opcoesForm, variantesForm);
    }

    private static OpcaoForm paraOpcao(OpcaoEdicao opcao) {
        if (opcao == null) {
            return null;
        }
        List<String> textos = opcao.valores().stream().map(valor -> valor == null ? null : valor.valor()).toList();
        return new OpcaoForm(opcao.nome(), textos);
    }

    private static VarianteForm paraVariante(VarianteEdicao variante) {
        if (variante == null) {
            return null;
        }
        return new VarianteForm(variante.sku(), variante.preco(), variante.estoque(), variante.ativo(),
                variante.valores());
    }
}
