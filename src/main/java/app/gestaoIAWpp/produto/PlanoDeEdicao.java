package app.gestaoIAWpp.produto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * O que a edição de um produto muda (RN07 a RN09): casa os ids do formulário com o que está no banco, recusa o que não
 * é do produto (RN19) e diz o que sai (variantes, valores, opções), o que o Hibernate deve gravar e o que o estoque deve
 * regravar. Não toca no banco: lê o grafo já carregado e o altera em {@link #aplicarEm}. O formulário já passou pela
 * {@link ValidacaoProduto}, que mantém a ordem das listas, então {@code form} e {@code edicao} se correspondem por índice.
 */
final class PlanoDeEdicao {

    private final ProdutoEdicao edicao;
    private final ProdutoForm form;
    private final Set<UUID> opcoesExcluidas = new LinkedHashSet<>();
    private final Set<UUID> valoresExcluidos = new LinkedHashSet<>();
    // Itens mantidos cujo nome atual é o nome novo de outro: ganham um nome provisório antes (troca de nomes).
    private final Set<UUID> opcoesALiberar = new HashSet<>();
    private final Set<UUID> valoresALiberar = new HashSet<>();
    private final List<Variante> variantesExcluidas;
    private final List<AjusteEstoque> ajustes = new ArrayList<>();

    private PlanoDeEdicao(Produto produto, ProdutoEdicao edicao, ProdutoForm form) {
        this.edicao = edicao;
        this.form = form;
        conferirOpcoes(produto);
        this.variantesExcluidas = conferirVariantes(produto);
    }

    static PlanoDeEdicao de(Produto produto, ProdutoEdicao edicao, ProdutoForm form) {
        return new PlanoDeEdicao(produto, edicao, form);
    }

    /**
     * RN07: opção ou valor que o produto não tem é 400; opção excluída só se tinha um único valor. Os nomes em disputa
     * entre itens mantidos são separados por {@link #liberarNomes}.
     */
    private void conferirOpcoes(Produto produto) {
        Map<UUID, Opcao> doBanco = porId(produto.getOpcoes(), Opcao::getId);
        Set<UUID> mantidas = new HashSet<>();
        Set<UUID> valoresMantidos = new HashSet<>();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = edicao.opcoes();
        for (int i = 0; i < opcoes.size(); i++) {
            ProdutoEdicao.OpcaoEdicao opcaoEdicao = opcoes.get(i);
            if (opcaoEdicao.id() == null) {
                conferirValoresDeOpcaoNova(opcaoEdicao);
                continue;
            }
            Opcao opcao = doBanco.get(opcaoEdicao.id());
            if (opcao == null) {
                throw new CadastroInvalidoException("Opção não encontrada neste produto.");
            }
            if (!mantidas.add(opcao.getId())) {
                throw new CadastroInvalidoException("A opção " + opcao.getNome() + " foi informada mais de uma vez.");
            }
            conferirValores(opcao, opcaoEdicao, form.opcoes().get(i), valoresMantidos);
        }
        conferirNomesDasOpcoes(doBanco, opcoes);
        for (Opcao opcao : doBanco.values()) {
            excluirSeSaiu(opcao, mantidas, valoresMantidos);
        }
    }

    private static void conferirValoresDeOpcaoNova(ProdutoEdicao.OpcaoEdicao opcaoEdicao) {
        if (opcaoEdicao.valores().stream().anyMatch(valor -> valor.id() != null)) {
            throw new CadastroInvalidoException("Valor não encontrado neste produto.");
        }
    }

    private void conferirNomesDasOpcoes(Map<UUID, Opcao> doBanco, List<ProdutoEdicao.OpcaoEdicao> opcoes) {
        opcoesALiberar.addAll(nomesAindaEmUso(opcoes.stream().map(ProdutoEdicao.OpcaoEdicao::id).toList(),
                form.opcoes().stream().map(OpcaoForm::nome).toList(),
                id -> doBanco.get(id).getNome()));
    }

    private void conferirValores(Opcao opcao, ProdutoEdicao.OpcaoEdicao opcaoEdicao, OpcaoForm formulario,
            Set<UUID> valoresMantidos) {
        Map<UUID, ValorOpcao> doBanco = porId(opcao.getValores(), ValorOpcao::getId);
        List<UUID> ids = opcaoEdicao.valores().stream().map(ProdutoEdicao.ValorEdicao::id).toList();
        for (UUID id : ids) {
            if (id != null && (!doBanco.containsKey(id) || !valoresMantidos.add(id))) {
                throw new CadastroInvalidoException("Valor não encontrado neste produto.");
            }
        }
        valoresALiberar.addAll(nomesAindaEmUso(ids, formulario.valores(), id -> doBanco.get(id).getValor()));
    }

    /** Os itens mantidos cujo nome atual é o nome novo de outro item: o UNIQUE do banco recusaria a colisão no flush. */
    private static Set<UUID> nomesAindaEmUso(List<UUID> ids, List<String> novos, Function<UUID, String> nomeAtual) {
        Set<UUID> emUso = new HashSet<>();
        for (int i = 0; i < ids.size(); i++) {
            for (UUID outro : ids) {
                if (outro != null && !outro.equals(ids.get(i)) && novos.get(i).equals(nomeAtual.apply(outro))) {
                    emUso.add(outro);
                }
            }
        }
        return emUso;
    }

    /**
     * Troca de nomes (P e M viram M e P) ou nome reaproveitado (P vira PP e entra outro P): o Hibernate grava os INSERTs
     * antes dos UPDATEs e o UNIQUE recusaria o meio do caminho. Quem tem o nome em disputa ganha um provisório, que o
     * chamador grava (flush) antes do {@link #aplicarEm}. Devolve se houve algum.
     */
    boolean liberarNomes(Produto produto) {
        for (Opcao opcao : produto.getOpcoes()) {
            if (opcoesALiberar.contains(opcao.getId())) {
                opcao.atualizar("~" + UUID.randomUUID(), opcao.getPosicao());
            }
            for (ValorOpcao valor : opcao.getValores()) {
                if (valoresALiberar.contains(valor.getId())) {
                    valor.atualizar("~" + UUID.randomUUID(), valor.getPosicao());
                }
            }
        }
        return !opcoesALiberar.isEmpty() || !valoresALiberar.isEmpty();
    }

    private void excluirSeSaiu(Opcao opcao, Set<UUID> opcoesMantidas, Set<UUID> valoresMantidos) {
        boolean mantida = opcoesMantidas.contains(opcao.getId());
        if (!mantida && opcao.getValores().size() > 1) {
            throw new CadastroInvalidoException("Remova os valores da opção " + opcao.getNome() + " antes de excluí-la.");
        }
        if (!mantida) {
            opcoesExcluidas.add(opcao.getId());
        }
        opcao.getValores().stream().map(ValorOpcao::getId)
                .filter(id -> !mantida || !valoresMantidos.contains(id))
                .forEach(valoresExcluidos::add);
    }

    /** RN08, RN19: variante que não é do produto é 404; a que não veio no formulário sai. Anota o que o estoque regrava. */
    private List<Variante> conferirVariantes(Produto produto) {
        Map<UUID, Variante> doBanco = porId(produto.getVariantes(), Variante::getId);
        Set<UUID> mantidas = new HashSet<>();
        for (ProdutoEdicao.VarianteEdicao v : edicao.variantes()) {
            if (v.id() == null) {
                continue;
            }
            Variante variante = doBanco.get(v.id());
            if (variante == null) {
                throw new VarianteNaoEncontradaException();
            }
            if (!mantidas.add(v.id()) || v.estoqueAnterior() == null) {
                throw new CadastroInvalidoException(
                        "Informe uma vez cada variante, com o estoque que o painel mostrava.");
            }
            if (!v.estoque().equals(v.estoqueAnterior())) {
                ajustes.add(new AjusteEstoque(v.id(), v.estoqueAnterior(), v.estoque()));
            }
        }
        ajustes.sort(Comparator.comparing(AjusteEstoque::varianteId));
        return produto.getVariantes().stream()
                .filter(v -> !mantidas.contains(v.getId()))
                .sorted(ProdutoService.ORDEM_VARIANTES)
                .toList();
    }

    List<Variante> variantesExcluidas() {
        return variantesExcluidas;
    }

    Set<UUID> valoresExcluidos() {
        return valoresExcluidos;
    }

    Set<UUID> opcoesExcluidas() {
        return opcoesExcluidas;
    }

    /** Os estoques que o atendente mudou, por id da variante (RN09). */
    List<AjusteEstoque> ajustes() {
        return ajustes;
    }

    /**
     * Grava no grafo (lido de novo depois das exclusões) o que o formulário diz: dados do produto, opções e valores
     * renomeados ou novos, variantes alteradas ou novas. O estoque só entra na variante nova (D05, RN09). Os ids novos
     * saem do {@code flush} do chamador, pelo {@code cascade} do produto.
     */
    void aplicarEm(Produto produto) {
        produto.atualizar(form.nome(), form.descricao(), form.categoriaId(), form.ativo());
        Map<UUID, Opcao> opcoes = porId(produto.getOpcoes(), Opcao::getId);
        List<Map<String, ValorOpcao>> valoresPorOpcao = new ArrayList<>();
        for (int i = 0; i < form.opcoes().size(); i++) {
            Opcao opcao = opcaoDe(produto, opcoes, edicao.opcoes().get(i).id(), form.opcoes().get(i), i);
            valoresPorOpcao.add(aplicarValores(opcao, edicao.opcoes().get(i), form.opcoes().get(i)));
        }
        Map<UUID, Variante> variantes = porId(produto.getVariantes(), Variante::getId);
        for (int k = 0; k < form.variantes().size(); k++) {
            VarianteForm formulario = form.variantes().get(k);
            Set<ValorOpcao> valores = new LinkedHashSet<>();
            for (int i = 0; i < valoresPorOpcao.size(); i++) {
                valores.add(valoresPorOpcao.get(i).get(formulario.valores().get(i)));
            }
            UUID id = edicao.variantes().get(k).id();
            if (id == null) {
                produto.adicionarVariante(new Variante(produto, formulario.sku(), formulario.preco(),
                        formulario.estoque(), formulario.ativo(), valores));
            } else {
                variantes.get(id).atualizar(formulario.sku(), formulario.preco(), formulario.ativo(), valores);
            }
        }
    }

    private static Opcao opcaoDe(Produto produto, Map<UUID, Opcao> doBanco, UUID id, OpcaoForm formulario, int posicao) {
        if (id == null) {
            Opcao nova = new Opcao(produto, formulario.nome(), posicao);
            produto.adicionarOpcao(nova);
            return nova;
        }
        Opcao opcao = doBanco.get(id);
        opcao.atualizar(formulario.nome(), posicao);
        return opcao;
    }

    /** Renomeia, reposiciona ou cria cada valor; devolve cada um pelo texto, que é como a variante o referencia. */
    private static Map<String, ValorOpcao> aplicarValores(Opcao opcao, ProdutoEdicao.OpcaoEdicao edicao,
            OpcaoForm formulario) {
        Map<UUID, ValorOpcao> doBanco = porId(opcao.getValores(), ValorOpcao::getId);
        Map<String, ValorOpcao> porTexto = new HashMap<>();
        for (int j = 0; j < formulario.valores().size(); j++) {
            String texto = formulario.valores().get(j);
            UUID id = edicao.valores().get(j).id();
            ValorOpcao valor;
            if (id == null) {
                valor = new ValorOpcao(opcao, texto, j);
                opcao.adicionarValor(valor);
            } else {
                valor = doBanco.get(id);
                valor.atualizar(texto, j);
            }
            porTexto.put(texto, valor);
        }
        return porTexto;
    }

    private static <T> Map<UUID, T> porId(java.util.Collection<T> itens, Function<T, UUID> id) {
        return itens.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
