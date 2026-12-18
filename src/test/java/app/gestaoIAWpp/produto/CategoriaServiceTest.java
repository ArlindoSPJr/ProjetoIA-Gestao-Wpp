package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

class CategoriaServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID ID = UUID.randomUUID();

    private final CategoriaRepository repositorio = mock(CategoriaRepository.class);
    private final CategoriaService service = new CategoriaService(repositorio);

    private static Categoria categoria(UUID id, String nome) {
        return new Categoria(id, EMPRESA, nome, Normalizacao.chave(nome), null);
    }

    @Test
    @DisplayName("T01 cria com o nome sem os espaços das pontas e descrição vazia gravada como nula")
    void deveGravarNomeAparadoEDescricaoNula_quandoCriaCategoriaValida() {
        when(repositorio.inserir(any(), eq(EMPRESA), eq("Camisas"), eq("camisas"), isNull())).thenReturn(1);

        CategoriaResumo criada = service.criar(EMPRESA, "  Camisas ", "");

        assertThat(criada.nome()).isEqualTo("Camisas");
        assertThat(criada.descricao()).isNull();
        assertThat(criada.quantidadeProdutos()).isZero();
        verify(repositorio).inserir(criada.id(), EMPRESA, "Camisas", "camisas", null);
    }

    @Test
    @DisplayName("T05 a chave de unicidade reduz os espaços internos a um (RN01)")
    void deveReduzirEspacosInternosNaChave_quandoNomeTemEspacosDuplicados() {
        when(repositorio.inserir(any(), any(), any(), any(), any())).thenReturn(1);

        service.criar(EMPRESA, "Camisas   Polo", null);

        verify(repositorio).inserir(any(), eq(EMPRESA), eq("Camisas   Polo"), eq("camisas polo"), isNull());
    }

    @Test
    @DisplayName("T01 a descrição preenchida é guardada sem os espaços das pontas")
    void deveGuardarDescricaoAparada_quandoDescricaoPreenchida() {
        when(repositorio.inserir(any(), any(), any(), any(), any())).thenReturn(1);

        CategoriaResumo criada = service.criar(EMPRESA, "Camisas", " Camisas de algodão ");

        assertThat(criada.descricao()).isEqualTo("Camisas de algodão");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("T02 nome nulo, vazio ou só espaços é recusado antes de tocar o banco")
    void deveRecusarComCadastroInvalido_quandoNomeVazio(String nome) {
        assertThatThrownBy(() -> service.criar(EMPRESA, nome, null))
                .isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("Informe o nome da categoria.");
        verifyNoInteractions(repositorio);
    }

    @Test
    @DisplayName("T03 nome com 60 caracteres é aceito")
    void deveAceitarNome_quandoTem60Caracteres() {
        when(repositorio.inserir(any(), any(), any(), any(), any())).thenReturn(1);

        assertThat(service.criar(EMPRESA, "a".repeat(60), null).nome()).hasSize(60);
    }

    @Test
    @DisplayName("T03 nome com 61 caracteres é recusado; os espaços das pontas não contam")
    void deveRecusarNome_quandoTem61Caracteres() {
        assertThatThrownBy(() -> service.criar(EMPRESA, " " + "a".repeat(61) + " ", null))
                .isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("O nome da categoria pode ter até 60 caracteres.");
        verifyNoInteractions(repositorio);
    }

    @Test
    @DisplayName("T04 descrição com 300 caracteres é aceita")
    void deveAceitarDescricao_quandoTem300Caracteres() {
        when(repositorio.inserir(any(), any(), any(), any(), any())).thenReturn(1);

        assertThat(service.criar(EMPRESA, "Camisas", "d".repeat(300)).descricao()).hasSize(300);
    }

    @Test
    @DisplayName("T04 descrição com 301 caracteres é recusada")
    void deveRecusarDescricao_quandoTem301Caracteres() {
        assertThatThrownBy(() -> service.criar(EMPRESA, "Camisas", "d".repeat(301)))
                .isInstanceOf(CadastroInvalidoException.class)
                .hasMessage("A descrição pode ter até 300 caracteres.");
        verifyNoInteractions(repositorio);
    }

    @Test
    @DisplayName("T05 criar com nome que só difere por acento e caixa dá 409 com o nome que já existe")
    void deveRecusarComConflito_quandoNomeJaExisteSemAcento() {
        when(repositorio.inserir(any(), any(), any(), any(), any())).thenReturn(0);
        when(repositorio.findByEmpresaIdAndNomeNormalizado(EMPRESA, "camisas"))
                .thenReturn(Optional.of(categoria(ID, "Camisas")));

        assertThatThrownBy(() -> service.criar(EMPRESA, "Camísas", null))
                .isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Já existe a categoria “Camisas”.");
    }

    @Test
    @DisplayName("T05 renomear para o nome de outra categoria dá 409 e nada é gravado")
    void deveRecusarComConflito_quandoRenomeiaParaNomeDeOutraCategoria() {
        when(repositorio.findByEmpresaIdAndNomeNormalizado(EMPRESA, "camisas"))
                .thenReturn(Optional.of(categoria(UUID.randomUUID(), "Camisas")));

        assertThatThrownBy(() -> service.editar(EMPRESA, ID, "camisas", null))
                .isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Já existe a categoria “Camisas”.");
        verify(repositorio, never()).atualizar(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("T05 corrida no banco ao renomear: a violação da unicidade vira 409")
    void deveRecusarComConflito_quandoBancoRecusaNomeDuplicadoNaCorrida() {
        when(repositorio.atualizar(any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("uk"));

        assertThatThrownBy(() -> service.editar(EMPRESA, ID, "Casacos", null))
                .isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("Já existe uma categoria com esse nome.");
    }

    @Test
    @DisplayName("T06 renomear a própria categoria para outra caixa é aceito")
    void deveAceitarRenomear_quandoSoMudaACaixaDoProprioNome() {
        when(repositorio.findByEmpresaIdAndNomeNormalizado(EMPRESA, "camisas"))
                .thenReturn(Optional.of(categoria(ID, "Camisas")));
        when(repositorio.atualizar(ID, EMPRESA, "CAMISAS", "camisas", "algodão")).thenReturn(1);
        when(repositorio.contarProdutos(EMPRESA, ID)).thenReturn(3L);

        CategoriaResumo editada = service.editar(EMPRESA, ID, "CAMISAS", "algodão");

        assertThat(editada).isEqualTo(new CategoriaResumo(ID, "CAMISAS", "algodão", 3));
    }

    @Test
    @DisplayName("T07 editar categoria inexistente ou de outra empresa dá 404")
    void deveRecusarComNaoEncontrada_quandoEditaCategoriaInexistente() {
        when(repositorio.atualizar(any(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.editar(EMPRESA, ID, "Camisas", null))
                .isInstanceOf(CategoriaNaoEncontradaException.class)
                .hasMessage("Categoria não encontrada.");
    }

    @Test
    @DisplayName("T07 apagar categoria inexistente ou de outra empresa dá 404")
    void deveRecusarComNaoEncontrada_quandoApagaCategoriaInexistente() {
        when(repositorio.apagar(EMPRESA, ID)).thenReturn(0);

        assertThatThrownBy(() -> service.apagar(EMPRESA, ID)).isInstanceOf(CategoriaNaoEncontradaException.class);
    }

    @Test
    @DisplayName("RN02 apagar categoria existente delega o DELETE da empresa")
    void deveApagar_quandoCategoriaExiste() {
        when(repositorio.apagar(EMPRESA, ID)).thenReturn(1);

        service.apagar(EMPRESA, ID);

        verify(repositorio).apagar(EMPRESA, ID);
    }

    @Test
    @DisplayName("T09 a lista sai em ordem alfabética sem acento nem caixa")
    void deveListarEmOrdemAlfabeticaNormalizada_quandoHaVariasCategorias() {
        when(repositorio.resumos(EMPRESA)).thenReturn(List.of(
                new CategoriaResumo(UUID.randomUUID(), "Camisas", null, 3),
                new CategoriaResumo(UUID.randomUUID(), "acessórios", "Bonés", 0),
                new CategoriaResumo(UUID.randomUUID(), "Ábaco", null, 1)));

        assertThat(service.listar(EMPRESA)).extracting(CategoriaResumo::nome)
                .containsExactly("Ábaco", "acessórios", "Camisas");
    }
}
