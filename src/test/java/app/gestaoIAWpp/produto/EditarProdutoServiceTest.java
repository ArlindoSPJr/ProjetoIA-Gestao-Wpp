package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.empresa.ConfiguracaoEmpresa;
import app.gestaoIAWpp.empresa.ConfiguracaoEmpresaService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import org.mockito.InOrder;

/**
 * {@code CadastroProdutoService.editar} (RN07 a RN10) sobre repositórios mockados: o que o serviço decide sozinho
 * (ordem das checagens, formulário x entidades). O que depende do SQL (versão, exclusão, estoque no banco) fica no IT.
 */
class EditarProdutoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final CatalogoTeste catalogo = new CatalogoTeste(EMPRESA);
    private final ProdutoRepository produtos = mock(ProdutoRepository.class);
    private final VarianteRepository variantes = mock(VarianteRepository.class);
    private Produto camisa;
    private Variante pretaM;
    private Variante pretaG;

    /** Camisa Básica: Cor (Preta, Areia) x Tamanho (M, G), com Preta·M (12), Preta·G (3) e Areia·M (8). */
    private void camisaBasica() {
        camisa = catalogo.produto("Camisa Básica", "Algodão", null);
        ValorOpcao[] cor = catalogo.opcao(camisa, "Cor", 0, "Preta", "Areia");
        ValorOpcao[] tamanho = catalogo.opcao(camisa, "Tamanho", 1, "M", "G");
        pretaM = catalogo.variante(camisa, "49.90", 12, cor[0], tamanho[0]);
        pretaG = catalogo.variante(camisa, "49.90", 3, cor[0], tamanho[1]);
        catalogo.variante(camisa, "49.90", 8, cor[1], tamanho[0]);
        when(produtos.existsByIdAndEmpresaId(camisa.getId(), EMPRESA)).thenReturn(true);
        when(produtos.incrementarVersao(EMPRESA, camisa.getId(), 4)).thenReturn(1);
        when(produtos.detalheDaEmpresa(EMPRESA, camisa.getId())).thenReturn(Optional.of(camisa));
        when(variantes.ajustarEstoque(any(), anyInt(), anyInt())).thenReturn(1);
    }

    private CadastroProdutoService service() {
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        when(configuracao.ver(EMPRESA)).thenReturn(new ConfiguracaoEmpresa(3));
        return new CadastroProdutoService(produtos, catalogo.categoriaRepository(), variantes, configuracao);
    }

    /** O formulário que devolve o produto exatamente como está (versão 4), para cada teste mudar só o que importa. */
    private ProdutoEdicao igual() {
        List<ProdutoEdicao.OpcaoEdicao> opcoes = camisa.getOpcoes().stream()
                .sorted((a, b) -> Integer.compare(a.getPosicao(), b.getPosicao()))
                .map(o -> new ProdutoEdicao.OpcaoEdicao(o.getId(), o.getNome(), o.getValores().stream()
                        .sorted((a, b) -> Integer.compare(a.getPosicao(), b.getPosicao()))
                        .map(v -> new ProdutoEdicao.ValorEdicao(v.getId(), v.getValor())).toList()))
                .toList();
        List<ProdutoEdicao.VarianteEdicao> variantes = camisa.getVariantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.getId(), v.getSku(), v.getPreco(),
                        v.getQuantidadeEstoque(), v.getQuantidadeEstoque(), v.isAtivo(),
                        v.valoresOrdenados().stream().map(ValorOpcao::getValor).toList()))
                .toList();
        return new ProdutoEdicao(4, camisa.getNome(), camisa.getDescricao(), null, true, opcoes, variantes);
    }

    private ProdutoDetalhe editar(ProdutoEdicao edicao) {
        return service().editar(EMPRESA, camisa.getId(), edicao);
    }

    private static ProdutoEdicao comNome(ProdutoEdicao e, String nome) {
        return new ProdutoEdicao(e.versao(), nome, e.descricao(), e.categoriaId(), e.ativo(), e.opcoes(),
                e.variantes());
    }

    @Test
    @DisplayName("T39 produto que não existe na empresa é 404 e nada é gravado")
    void deveRecusarComNaoEncontrado_quandoProdutoNaoExisteNaEmpresa() {
        camisaBasica();
        ProdutoEdicao edicao = igual();
        UUID desconhecido = UUID.randomUUID();

        assertThatThrownBy(() -> service().editar(EMPRESA, desconhecido, edicao))
                .isInstanceOf(ProdutoNaoEncontradoException.class);
        verify(produtos, never()).incrementarVersao(any(), any(), anyInt());
    }

    @Test
    @DisplayName("RN04 dado inválido é 400 antes de qualquer gravação, inclusive da versão")
    void deveRecusarComBadRequest_quandoFormularioInvalido() {
        camisaBasica();

        assertThatThrownBy(() -> editar(comNome(igual(), "  ")))
                .isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("O nome do produto é obrigatório.");
        verify(produtos, never()).incrementarVersao(any(), any(), anyInt());
    }

    @Test
    @DisplayName("RN10 formulário sem versão é 400")
    void deveRecusarComBadRequest_quandoSemVersao() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao semVersao = new ProdutoEdicao(null, e.nome(), e.descricao(), e.categoriaId(), e.ativo(),
                e.opcoes(), e.variantes());

        assertThatThrownBy(() -> editar(semVersao)).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Informe a versão do produto.");
    }

    @Test
    @DisplayName("T37 CA11 versão diferente da do banco é 409 e nada mais é gravado")
    void deveRecusarComConflito_quandoVersaoDiferente() {
        camisaBasica();
        when(produtos.incrementarVersao(EMPRESA, camisa.getId(), 3)).thenReturn(0);
        ProdutoEdicao e = igual();
        ProdutoEdicao antiga = new ProdutoEdicao(3, "Outro nome", e.descricao(), e.categoriaId(), e.ativo(),
                e.opcoes(), e.variantes());

        assertThatThrownBy(() -> editar(antiga)).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.");
        assertThat(camisa.getNome()).isEqualTo("Camisa Básica");
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("RN04 nome, descrição, categoria e ativo são regravados no produto")
    void deveAtualizarOsDadosDoProduto_quandoFormularioValido() {
        camisaBasica();
        UUID categoria = catalogo.idDaCategoria("Camisas");
        ProdutoEdicao e = igual();

        ProdutoDetalhe detalhe = editar(new ProdutoEdicao(4, "  Camisa Nova ", "", categoria, false, e.opcoes(),
                e.variantes()));

        assertThat(detalhe.nome()).isEqualTo("Camisa Nova");
        assertThat(detalhe.descricao()).isNull();
        assertThat(detalhe.categoriaId()).isEqualTo(categoria);
        assertThat(detalhe.categoria()).isEqualTo("Camisas");
        assertThat(detalhe.ativo()).isFalse();
    }

    @Test
    @DisplayName("T15 categoria que não é da empresa é 400 'Categoria não encontrada.'")
    void deveRecusarComBadRequest_quandoCategoriaNaoExiste() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao comCategoriaAlheia = new ProdutoEdicao(4, e.nome(), e.descricao(), UUID.randomUUID(), true,
                e.opcoes(), e.variantes());

        assertThatThrownBy(() -> editar(comCategoriaAlheia)).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Categoria não encontrada.");
        assertThat(camisa.getCategoriaId()).isNull();
    }

    @Test
    @DisplayName("sem mudança nenhuma o produto continua igual e nada é excluído nem tem o estoque regravado")
    void deveDevolverOMesmoDetalhe_quandoNadaMudou() {
        camisaBasica();

        ProdutoDetalhe detalhe = editar(igual());

        assertThat(detalhe.nome()).isEqualTo("Camisa Básica");
        assertThat(detalhe.variantes()).hasSize(3);
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
        verify(variantes, never()).excluir(any());
        verify(produtos, never()).excluirValores(any());
        verify(produtos, never()).excluirOpcoes(any());
    }

    // ---- RN07: opções e valores ----

    private static ProdutoEdicao.VarianteEdicao nova(String preco, int estoque, String... valores) {
        return new ProdutoEdicao.VarianteEdicao(null, null, new BigDecimal(preco), estoque, null, true,
                List.of(valores));
    }

    private static ProdutoEdicao com(ProdutoEdicao e, List<ProdutoEdicao.OpcaoEdicao> opcoes,
            List<ProdutoEdicao.VarianteEdicao> variantes) {
        return new ProdutoEdicao(e.versao(), e.nome(), e.descricao(), e.categoriaId(), e.ativo(), opcoes, variantes);
    }

    private static <T> List<T> mais(List<T> lista, T... novos) {
        List<T> todos = new ArrayList<>(lista);
        todos.addAll(List.of(novos));
        return todos;
    }

    private Optional<Variante> daCamisa(String nome) {
        return camisa.getVariantes().stream()
                .filter(v -> v.valoresOrdenados().stream().map(ValorOpcao::getValor)
                        .reduce((a, b) -> a + " · " + b).orElse("").equals(nome))
                .findFirst();
    }

    @Test
    @DisplayName("T27 CA06 valor novo numa opção existente cria as variantes novas e as antigas mantêm id e estoque")
    void deveCriarVariantesNovas_quandoAcrescentaValorNaOpcao() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = new ArrayList<>(e.opcoes());
        ProdutoEdicao.OpcaoEdicao tamanho = opcoes.get(1);
        opcoes.set(1, new ProdutoEdicao.OpcaoEdicao(tamanho.id(), tamanho.nome(),
                mais(tamanho.valores(), new ProdutoEdicao.ValorEdicao(null, "GG"))));
        UUID idPretaM = pretaM.getId();

        ProdutoDetalhe detalhe = editar(com(e, opcoes,
                mais(e.variantes(), nova("59.90", 0, "Preta", "GG"), nova("59.90", 0, "Areia", "GG"))));

        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome)
                .containsExactlyInAnyOrder("Preta · M", "Preta · G", "Areia · M", "Preta · GG", "Areia · GG");
        assertThat(detalhe.opcoes().get(1).valores()).extracting(OpcaoDetalhe.Valor::valor)
                .containsExactly("M", "G", "GG");
        assertThat(daCamisa("Preta · M")).get().satisfies(v -> {
            assertThat(v.getId()).isEqualTo(idPretaM);
            assertThat(v.getQuantidadeEstoque()).isEqualTo(12);
        });
        assertThat(daCamisa("Preta · GG")).get().satisfies(v -> {
            assertThat(v.getQuantidadeEstoque()).isZero();
            assertThat(v.getPreco()).isEqualByComparingTo("59.90");
        });
    }

    @Test
    @DisplayName("T28 CA07 opção nova com valor para as variantes existentes: elas mantêm id e estoque e ganham o valor")
    void deveLigarOValorNovoAsVariantesExistentes_quandoAcrescentaOpcao() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> existentes = e.variantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                        v.ativo(), mais(v.valores(), "Algodão")))
                .toList();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = mais(e.opcoes(), new ProdutoEdicao.OpcaoEdicao(null, "Tecido",
                List.of(new ProdutoEdicao.ValorEdicao(null, "Algodão"))));
        UUID idPretaM = pretaM.getId();

        ProdutoDetalhe detalhe = editar(com(e, opcoes, existentes));

        assertThat(detalhe.opcoes()).extracting(OpcaoDetalhe::nome).containsExactly("Cor", "Tamanho", "Tecido");
        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome)
                .containsExactlyInAnyOrder("Preta · M · Algodão", "Preta · G · Algodão", "Areia · M · Algodão");
        assertThat(pretaM.getId()).isEqualTo(idPretaM);
        assertThat(pretaM.getQuantidadeEstoque()).isEqualTo(12);
        assertThat(pretaM.getValores()).hasSize(3);
    }

    @Test
    @DisplayName("T29 opção nova sem valor para uma variante existente é 400 e nada é excluído")
    void deveRecusarComBadRequest_quandoVarianteExistenteSemValorDaOpcaoNova() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = mais(e.opcoes(), new ProdutoEdicao.OpcaoEdicao(null, "Tecido",
                List.of(new ProdutoEdicao.ValorEdicao(null, "Algodão"))));

        assertThatThrownBy(() -> editar(com(e, opcoes, e.variantes()))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Cada variante precisa de um valor de cada opção.");
        verify(variantes, never()).excluir(any());
    }

    @Test
    @DisplayName("T31 renomear opção e valor mantém os ids e as variantes")
    void deveManterIdsEVariantes_quandoRenomeiaOpcaoEValor() {
        camisaBasica();
        ProdutoEdicao e = igual();
        UUID idCor = camisa.getOpcoes().stream().filter(o -> o.getNome().equals("Cor")).findFirst().orElseThrow().getId();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = e.opcoes().stream().map(o -> {
            if (!o.nome().equals("Cor")) {
                return o;
            }
            return new ProdutoEdicao.OpcaoEdicao(o.id(), "Cores", o.valores().stream()
                    .map(v -> new ProdutoEdicao.ValorEdicao(v.id(), v.valor().equals("Preta") ? "Preto" : v.valor()))
                    .toList());
        }).toList();
        List<ProdutoEdicao.VarianteEdicao> renomeadas = e.variantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                        v.ativo(), v.valores().stream().map(t -> t.equals("Preta") ? "Preto" : t).toList()))
                .toList();

        ProdutoDetalhe detalhe = editar(com(e, opcoes, renomeadas));

        assertThat(detalhe.opcoes().get(0).id()).isEqualTo(idCor);
        assertThat(detalhe.opcoes().get(0).nome()).isEqualTo("Cores");
        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome)
                .containsExactlyInAnyOrder("Preto · M", "Preto · G", "Areia · M");
        verify(variantes, never()).excluir(any());
        verify(produtos, never()).excluirValores(any());
    }

    @Test
    @DisplayName("T30 opção com um único valor pode ser excluída: o valor sai e as variantes perdem o valor")
    void deveExcluirAOpcao_quandoTinhaUmSoValor() {
        camisaBasica();
        Produto bone = catalogo.produto("Boné", null, null);
        ValorOpcao[] unica = catalogo.opcao(bone, "Aba", 0, "Curva");
        ValorOpcao[] cor = catalogo.opcao(bone, "Cor", 1, "Preto", "Azul");
        Variante preto = catalogo.variante(bone, "39.90", 4, unica[0], cor[0]);
        catalogo.variante(bone, "39.90", 6, unica[0], cor[1]);
        UUID idAba = bone.getOpcoes().stream().filter(o -> o.getNome().equals("Aba")).findFirst().orElseThrow().getId();
        when(produtos.existsByIdAndEmpresaId(bone.getId(), EMPRESA)).thenReturn(true);
        when(produtos.incrementarVersao(EMPRESA, bone.getId(), 0)).thenReturn(1);
        when(produtos.detalheDaEmpresa(EMPRESA, bone.getId())).thenReturn(Optional.of(bone));
        ProdutoEdicao formulario = formularioDe(bone, 0);
        List<ProdutoEdicao.OpcaoEdicao> semAba = formulario.opcoes().stream().filter(o -> !o.nome().equals("Aba")).toList();
        List<ProdutoEdicao.VarianteEdicao> semValor = formulario.variantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                        v.ativo(), v.valores().subList(1, 2)))
                .toList();

        service().editar(EMPRESA, bone.getId(), com(formulario, semAba, semValor));

        assertThat(preto.getValores()).hasSize(1);
        verify(produtos).excluirValores(argThat(ids -> ids.size() == 1 && ids.contains(unica[0].getId())));
        verify(produtos).excluirOpcoes(argThat(ids -> ids.size() == 1 && ids.contains(idAba)));
        verify(variantes, never()).excluir(any());
    }

    @Test
    @DisplayName("T30 opção com vários valores não pode ser excluída (400)")
    void deveRecusarComBadRequest_quandoExcluiOpcaoComVariosValores() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> semTamanho = e.opcoes().stream().filter(o -> !o.nome().equals("Tamanho")).toList();
        List<ProdutoEdicao.VarianteEdicao> variantesDeCor = List.of(
                new ProdutoEdicao.VarianteEdicao(pretaM.getId(), null, pretaM.getPreco(), 12, 12, true, List.of("Preta")));

        assertThatThrownBy(() -> editar(com(e, semTamanho, variantesDeCor)))
                .isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Remova os valores da opção Tamanho antes de excluí-la.");
        verify(produtos, never()).excluirOpcoes(any());
    }

    @Test
    @DisplayName("RN19 id de opção, de valor ou de variante que não é do produto é recusado")
    void deveRecusar_quandoIdNaoPertenceAoProduto() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> opcaoAlheia = new ArrayList<>(e.opcoes());
        opcaoAlheia.set(0, new ProdutoEdicao.OpcaoEdicao(UUID.randomUUID(), "Cor", e.opcoes().get(0).valores()));
        List<ProdutoEdicao.OpcaoEdicao> valorAlheio = new ArrayList<>(e.opcoes());
        valorAlheio.set(0, new ProdutoEdicao.OpcaoEdicao(e.opcoes().get(0).id(), "Cor",
                mais(e.opcoes().get(0).valores().subList(0, 1), new ProdutoEdicao.ValorEdicao(UUID.randomUUID(), "Areia"))));
        List<ProdutoEdicao.VarianteEdicao> varianteAlheia = new ArrayList<>(e.variantes());
        ProdutoEdicao.VarianteEdicao primeira = varianteAlheia.get(0);
        varianteAlheia.set(0, new ProdutoEdicao.VarianteEdicao(UUID.randomUUID(), primeira.sku(), primeira.preco(),
                primeira.estoque(), primeira.estoqueAnterior(), primeira.ativo(), primeira.valores()));

        assertThatThrownBy(() -> editar(com(e, opcaoAlheia, e.variantes()))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Opção não encontrada neste produto.");
        assertThatThrownBy(() -> editar(com(e, valorAlheio, e.variantes()))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Valor não encontrado neste produto.");
        assertThatThrownBy(() -> editar(com(e, e.opcoes(), varianteAlheia)))
                .isInstanceOf(VarianteNaoEncontradaException.class);
    }

    @Test
    @DisplayName("RN07 trocar os nomes de dois valores na mesma edição é aceito, em duas fases para não bater no UNIQUE")
    void deveTrocarOsNomes_quandoTrocaOsNomesDeDoisValores() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao.OpcaoEdicao cor = e.opcoes().stream().filter(o -> o.nome().equals("Cor")).findFirst().orElseThrow();
        ProdutoEdicao.OpcaoEdicao trocada = new ProdutoEdicao.OpcaoEdicao(cor.id(), cor.nome(), List.of(
                new ProdutoEdicao.ValorEdicao(cor.valores().get(0).id(), cor.valores().get(1).valor()),
                new ProdutoEdicao.ValorEdicao(cor.valores().get(1).id(), cor.valores().get(0).valor())));
        List<ProdutoEdicao.OpcaoEdicao> opcoes = e.opcoes().stream().map(o -> o == cor ? trocada : o).toList();
        List<ProdutoEdicao.VarianteEdicao> variantes = e.variantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                        v.ativo(), v.valores().stream().map(t -> t.equals("Preta") ? "Areia" : t.equals("Areia") ? "Preta" : t).toList()))
                .toList();

        ProdutoDetalhe detalhe = editar(com(e, opcoes, variantes));

        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome)
                .containsExactlyInAnyOrder("Areia · M", "Areia · G", "Preta · M");
        // a primeira fase grava nomes provisórios e o flush manda o UPDATE antes da segunda
        verify(produtos, times(2)).flush();
    }

    @Test
    @DisplayName("RN07 trocar os nomes de duas opções na mesma edição é aceito")
    void deveTrocarOsNomes_quandoTrocaOsNomesDeDuasOpcoes() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao.OpcaoEdicao primeira = e.opcoes().get(0);
        ProdutoEdicao.OpcaoEdicao segunda = e.opcoes().get(1);
        List<ProdutoEdicao.OpcaoEdicao> opcoes = List.of(
                new ProdutoEdicao.OpcaoEdicao(primeira.id(), segunda.nome(), primeira.valores()),
                new ProdutoEdicao.OpcaoEdicao(segunda.id(), primeira.nome(), segunda.valores()));

        ProdutoDetalhe detalhe = editar(com(e, opcoes, e.variantes()));

        assertThat(detalhe.opcoes()).extracting(OpcaoDetalhe::nome).containsExactly("Tamanho", "Cor");
    }

    @Test
    @DisplayName("RN07 sem colisão de nomes só há um flush")
    void deveFazerUmSoFlush_quandoNenhumNomeColide() {
        camisaBasica();

        editar(igual());

        verify(produtos, times(1)).flush();
    }

    @Test
    @DisplayName("RN19 opção, valor ou variante informados duas vezes são recusados")
    void deveRecusarComBadRequest_quandoIdRepetido() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao.OpcaoEdicao cor = e.opcoes().get(0);
        ProdutoEdicao.OpcaoEdicao tamanho = e.opcoes().get(1);
        List<ProdutoEdicao.OpcaoEdicao> opcaoRepetida = List.of(cor,
                new ProdutoEdicao.OpcaoEdicao(cor.id(), "Outra", tamanho.valores()));
        List<ProdutoEdicao.OpcaoEdicao> valorRepetido = List.of(cor, new ProdutoEdicao.OpcaoEdicao(tamanho.id(), "Tamanho",
                List.of(new ProdutoEdicao.ValorEdicao(cor.valores().get(0).id(), "M"), tamanho.valores().get(1))));
        ProdutoEdicao.VarianteEdicao primeira = e.variantes().get(0);
        List<ProdutoEdicao.VarianteEdicao> varianteRepetida = List.of(primeira,
                new ProdutoEdicao.VarianteEdicao(primeira.id(), "OUTRO", primeira.preco(), primeira.estoque(),
                        primeira.estoqueAnterior(), primeira.ativo(), e.variantes().get(1).valores()));

        assertThatThrownBy(() -> editar(com(e, opcaoRepetida, e.variantes()))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("A opção Cor foi informada mais de uma vez.");
        assertThatThrownBy(() -> editar(com(e, valorRepetido, e.variantes()))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Valor não encontrado neste produto.");
        assertThatThrownBy(() -> editar(com(e, e.opcoes(), varianteRepetida))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Informe uma vez cada variante, com o estoque que o painel mostrava.");
    }

    @Test
    @DisplayName("RN04 PUT sem as listas de opções e de variantes é 400, não erro interno")
    void deveRecusarComBadRequest_quandoOsCamposDeListaNaoVieram() {
        camisaBasica();
        ProdutoEdicao e = igual();

        assertThatThrownBy(() -> editar(com(e, null, e.variantes()))).isInstanceOf(CadastroInvalidoException.class);
        assertThat(com(e, null, null).opcoes()).isEmpty();
        assertThat(com(e, null, null).variantes()).isEmpty();
        assertThat(new ProdutoEdicao.OpcaoEdicao(null, "X", null).valores()).isEmpty();
    }

    @Test
    @DisplayName("RN19 id de valor numa opção nova é 400, não erro interno")
    void deveRecusarComBadRequest_quandoOpcaoNovaTrazIdDeValor() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> opcoes = mais(e.opcoes(), new ProdutoEdicao.OpcaoEdicao(null, "Tecido",
                List.of(new ProdutoEdicao.ValorEdicao(UUID.randomUUID(), "Algodão"))));
        List<ProdutoEdicao.VarianteEdicao> variantes = e.variantes().stream()
                .map(v -> new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                        v.ativo(), mais(v.valores(), "Algodão")))
                .toList();

        assertThatThrownBy(() -> editar(com(e, opcoes, variantes))).isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Valor não encontrado neste produto.");
    }

    /** Como {@link #igual()}, para qualquer produto do catálogo. */
    private ProdutoEdicao formularioDe(Produto p, int versao) {
        Produto anterior = camisa;
        camisa = p;
        try {
            ProdutoEdicao e = igual();
            return new ProdutoEdicao(versao, e.nome(), e.descricao(), e.categoriaId(), e.ativo(), e.opcoes(),
                    e.variantes());
        } finally {
            camisa = anterior;
        }
    }

    // ---- RN08, RN09: variantes excluídas e estoque ----

    private static ProdutoEdicao.VarianteEdicao comEstoque(ProdutoEdicao.VarianteEdicao v, int estoque) {
        return new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), estoque, v.estoqueAnterior(), v.ativo(),
                v.valores());
    }

    private ProdutoEdicao.VarianteEdicao daEdicao(ProdutoEdicao e, Variante variante) {
        return e.variantes().stream().filter(v -> variante.getId().equals(v.id())).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("T36 RN09 estoque mudado pelo atendente é regravado com o valor que ele viu como condição")
    void deveRegravarOEstoque_quandoOAtendenteMudou() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream()
                .map(v -> v.id().equals(pretaM.getId()) ? comEstoque(v, 20) : v).toList();

        editar(com(e, e.opcoes(), novas));

        verify(variantes).ajustarEstoque(pretaM.getId(), 12, 20);
        verify(variantes, times(1)).ajustarEstoque(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("T35 CA10 estoque que mudou no meio da edição é 409 com o nome e o valor atual")
    void deveRecusarComConflito_quandoEstoqueMudouNoMeio() {
        camisaBasica();
        when(variantes.ajustarEstoque(pretaM.getId(), 12, 20)).thenReturn(0);
        when(variantes.estoqueAtual(pretaM.getId())).thenReturn(Optional.of(11));
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream()
                .map(v -> v.id().equals(pretaM.getId()) ? comEstoque(v, 20) : v).toList();

        assertThatThrownBy(() -> editar(com(e, e.opcoes(), novas))).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("O estoque de Preta · M mudou enquanto você editava (agora 11).");
    }

    @Test
    @DisplayName("RN09 variante existente sem o estoque que o modal viu é 400")
    void deveRecusarComBadRequest_quandoVarianteExistenteSemEstoqueAnterior() {
        camisaBasica();
        ProdutoEdicao e = igual();
        ProdutoEdicao.VarianteEdicao v = daEdicao(e, pretaM);
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream()
                .map(x -> x == v ? new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), null,
                        v.ativo(), v.valores()) : x).toList();

        assertThatThrownBy(() -> editar(com(e, e.opcoes(), novas))).isInstanceOf(CadastroInvalidoException.class);
        verify(variantes, never()).excluir(any());
    }

    @Test
    @DisplayName("T32 CA08 variante ausente do formulário que nunca foi a carrinho é excluída")
    void deveExcluirAVariante_quandoNuncaFoiACarrinho() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> semPretaG = e.variantes().stream()
                .filter(v -> !v.id().equals(pretaG.getId())).toList();

        editar(com(e, e.opcoes(), semPretaG));

        verify(variantes).excluir(argThat(ids -> ids.size() == 1 && ids.contains(pretaG.getId())));
    }

    @Test
    @DisplayName("T33 CA08 variante ausente que já foi a carrinho é 409 com o nome e nada é excluído")
    void deveRecusarComConflito_quandoVarianteExcluidaJaFoiACarrinho() {
        camisaBasica();
        when(variantes.idsJaEmCarrinho(any())).thenReturn(List.of(pretaG.getId()));
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> semPretaG = e.variantes().stream()
                .filter(v -> !v.id().equals(pretaG.getId())).toList();

        assertThatThrownBy(() -> editar(com(e, e.opcoes(), semPretaG))).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Preta · G já foi vendida; desative-a em vez de excluir.");
        verify(variantes, never()).excluir(any());
        verify(produtos, never()).excluirValores(any());
    }

    private ProdutoEdicao comPretaGMovidaParaAreiaG(ProdutoEdicao e) {
        List<ProdutoEdicao.VarianteEdicao> movida = e.variantes().stream()
                .map(v -> v.id().equals(pretaG.getId())
                        ? new ProdutoEdicao.VarianteEdicao(v.id(), v.sku(), v.preco(), v.estoque(), v.estoqueAnterior(),
                                v.ativo(), List.of("Areia", "G"))
                        : v)
                .toList();
        return com(e, e.opcoes(), movida);
    }

    @Test
    @DisplayName("RN08 variante existente que muda de combinação conta como exclusão: a antiga sai e a nova nasce")
    void deveExcluirAAntigaECriarANova_quandoVarianteExistenteMudaDeCombinacao() {
        camisaBasica();

        ProdutoDetalhe detalhe = editar(comPretaGMovidaParaAreiaG(igual()));

        verify(variantes).excluir(argThat(ids -> ids.size() == 1 && ids.contains(pretaG.getId())));
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome).contains("Areia · G");
    }

    @Test
    @DisplayName("RN08 D09 variante que mudou de combinação e já foi a carrinho é 409 e nada é gravado")
    void deveRecusarComConflito_quandoVarianteVendidaMudaDeCombinacao() {
        camisaBasica();
        when(variantes.idsJaEmCarrinho(any())).thenReturn(List.of(pretaG.getId()));

        assertThatThrownBy(() -> editar(comPretaGMovidaParaAreiaG(igual()))).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Preta · G já foi vendida; desative-a em vez de excluir.");
        verify(variantes, never()).excluir(any());
    }

    @Test
    @DisplayName("RN04 elemento nulo em opcoes, valores ou variantes é 400, não erro interno")
    void deveRecusarComBadRequest_quandoUmElementoDaListaENulo() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.OpcaoEdicao> opcaoNula = new ArrayList<>(e.opcoes());
        opcaoNula.set(0, null);
        List<ProdutoEdicao.OpcaoEdicao> valorNulo = new ArrayList<>(e.opcoes());
        valorNulo.set(0, new ProdutoEdicao.OpcaoEdicao(e.opcoes().get(0).id(), "Cor", Arrays.asList(
                e.opcoes().get(0).valores().get(0), null)));
        List<ProdutoEdicao.VarianteEdicao> varianteNula = new ArrayList<>(e.variantes());
        varianteNula.set(0, null);

        assertThatThrownBy(() -> editar(com(e, opcaoNula, e.variantes()))).isInstanceOf(CadastroInvalidoException.class);
        assertThatThrownBy(() -> editar(com(e, valorNulo, e.variantes()))).isInstanceOf(CadastroInvalidoException.class);
        assertThatThrownBy(() -> editar(com(e, e.opcoes(), varianteNula))).isInstanceOf(CadastroInvalidoException.class);
    }

    @Test
    @DisplayName("D09 as variantes a excluir são travadas antes de ler o item_carrinho, para um carrinho concorrente não escapar")
    void deveTravarAsVariantesAntesDeConferirOCarrinho_quandoExclui() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> semPretaG = e.variantes().stream()
                .filter(v -> !v.id().equals(pretaG.getId())).toList();

        editar(com(e, e.opcoes(), semPretaG));

        InOrder ordem = inOrder(variantes);
        ordem.verify(variantes).travar(argThat(ids -> ids.contains(pretaG.getId())));
        ordem.verify(variantes).idsJaEmCarrinho(any());
        ordem.verify(variantes).excluir(any());
    }

    // ---- RN06: SKU na edição ----

    private Variante deOutroProdutoComSku(String sku) {
        Produto outro = catalogo.produto("Calça", null, null);
        Variante v = CatalogoTeste.comId(new Variante(outro, sku, new BigDecimal("99.90"), 1, true,
                new java.util.LinkedHashSet<>()), UUID.randomUUID());
        outro.adicionarVariante(v);
        return v;
    }

    private static ProdutoEdicao.VarianteEdicao comSku(ProdutoEdicao.VarianteEdicao v, String sku) {
        return new ProdutoEdicao.VarianteEdicao(v.id(), sku, v.preco(), v.estoque(), v.estoqueAnterior(), v.ativo(),
                v.valores());
    }

    @Test
    @DisplayName("T26 SKU já usado por variante de outro produto é 409 com o nome dela")
    void deveRecusarComConflito_quandoSkuJaUsadoEmOutroProduto() {
        camisaBasica();
        when(variantes.comSkuDaEmpresa(EMPRESA)).thenReturn(List.of(deOutroProdutoComSku("CB-01")));
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream()
                .map(v -> v.id().equals(pretaM.getId()) ? comSku(v, " cb-01 ") : v).toList();

        assertThatThrownBy(() -> editar(com(e, e.opcoes(), novas))).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("O SKU cb-01 já é usado por Calça.");
    }

    @Test
    @DisplayName("T26 a variante pode manter o próprio SKU e reaproveitar o de uma variante excluída")
    void deveAceitar_quandoSkuEDoProprioProdutoOuDeVarianteExcluida() {
        camisaBasica();
        org.springframework.test.util.ReflectionTestUtils.setField(pretaM, "sku", "CB-PM");
        org.springframework.test.util.ReflectionTestUtils.setField(pretaG, "sku", "CB-PG");
        when(variantes.comSkuDaEmpresa(EMPRESA)).thenReturn(List.of(pretaM, pretaG));
        ProdutoEdicao e = igual();
        // Preta·G sai e a Areia·M passa a usar o SKU dela; Preta·M mantém o seu
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream()
                .filter(v -> !v.id().equals(pretaG.getId()))
                .map(v -> v.id().equals(pretaM.getId()) ? v : comSku(v, "CB-PG")).toList();

        editar(com(e, e.opcoes(), novas));

        verify(variantes).excluir(argThat(ids -> ids.contains(pretaG.getId())));
    }

    @Test
    @DisplayName("T26 o mesmo SKU em duas variantes do formulário é 409")
    void deveRecusarComConflito_quandoSkuRepetidoNoFormulario() {
        camisaBasica();
        ProdutoEdicao e = igual();
        List<ProdutoEdicao.VarianteEdicao> novas = e.variantes().stream().map(v -> comSku(v, "IGUAL")).toList();

        assertThatThrownBy(() -> editar(com(e, e.opcoes(), novas))).isInstanceOf(ConflitoNoCadastroException.class);
    }
}
