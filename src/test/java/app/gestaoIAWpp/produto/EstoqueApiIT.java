package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Contrato HTTP de {@code PUT /api/produtos/{id}/estoque} (CA12, CA18; RN11, RN19, D06): aplicação inteira, SQL real e
 * PostgreSQL via Testcontainers. Não é {@code @Transactional}: o "tudo ou nada" só se prova com a transação do serviço
 * commitando ou desfazendo de verdade (por isso o teste limpa o que cria).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EstoqueApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID outraEmpresa;

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM produto WHERE nome LIKE 'Zz Estoque%'");
        if (outraEmpresa != null) {
            jdbc.update("DELETE FROM empresa WHERE id = ?", outraEmpresa);
        }
    }

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID produto(UUID empresa, String nome) {
        return jdbc.queryForObject("INSERT INTO produto (empresa_id, nome, ativo) VALUES (?, ?, true) RETURNING id",
                UUID.class, empresa, nome);
    }

    private UUID variante(UUID produto, int estoque, boolean ativo) {
        return jdbc.queryForObject("""
                INSERT INTO variante (produto_id, preco, quantidade_estoque, ativo) VALUES (?, 10.00, ?, ?) RETURNING id
                """, UUID.class, produto, estoque, ativo);
    }

    /** Id escolhido: o serviço grava em ordem de id, e o T41 precisa que a desatualizada venha depois da outra. */
    private UUID varianteComId(UUID id, UUID produto, int estoque) {
        jdbc.update("INSERT INTO variante (id, produto_id, preco, quantidade_estoque, ativo) VALUES (?, ?, 10.00, ?, true)",
                id, produto, estoque);
        return id;
    }

    private int estoque(UUID variante) {
        return jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante);
    }

    private static String ajuste(UUID variante, int anterior, int novo) {
        return "{\"varianteId\":\"%s\",\"estoqueAnterior\":%d,\"estoqueNovo\":%d}".formatted(variante, anterior, novo);
    }

    private ResultActions ajustar(UUID produto, String corpo) throws Exception {
        return mvc.perform(put("/api/produtos/" + produto + "/estoque").contentType(MediaType.APPLICATION_JSON)
                .content(corpo));
    }

    @Test
    @DisplayName("T40 ajustar duas variantes grava as duas, devolve o detalhe e não muda a versão")
    void deveGravarAsDuasVariantes_quandoAjustesCoerentes() throws Exception {
        UUID produto = produto(lojaDemo(), "Zz Estoque Dois");
        UUID ativa = variante(produto, 12, true);
        UUID inativa = variante(produto, 5, false);

        ajustar(produto, "[" + ajuste(ativa, 12, 20) + "," + ajuste(inativa, 5, 0) + "]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(produto.toString()))
                .andExpect(jsonPath("$.versao").value(0))
                .andExpect(jsonPath("$.unidades").value(20))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].estoque".formatted(ativa)).value(20))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].estoque".formatted(inativa)).value(0));

        assertThat(estoque(ativa)).isEqualTo(20);
        assertThat(estoque(inativa)).isZero();
        assertThat(jdbc.queryForObject("SELECT versao FROM produto WHERE id = ?", Integer.class, produto)).isZero();
    }

    @Test
    @DisplayName("T41 variante mudada no meio: 409 com o nome e o valor atual, e a primeira também não é gravada")
    void deveDesfazerTudo_quandoUmaVarianteMudouNoMeio() throws Exception {
        UUID produto = produto(lojaDemo(), "Zz Estoque Conflito");
        UUID primeira = varianteComId(UUID.fromString("00000000-0000-0000-0000-00000000a001"), produto, 12);
        UUID segunda = varianteComId(UUID.fromString("00000000-0000-0000-0000-00000000a002"), produto, 9);

        // o atendente viu 8 na segunda, mas outro cliente já a deixou em 9; a primeira grava antes e precisa ser desfeita
        ajustar(produto, "[" + ajuste(primeira, 12, 20) + "," + ajuste(segunda, 8, 30) + "]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value(containsString("Zz Estoque Conflito mudou enquanto você editava (agora 9)")));

        assertThat(estoque(primeira)).isEqualTo(12);
        assertThat(estoque(segunda)).isEqualTo(9);
    }

    @Test
    @DisplayName("CA18 produto de outra empresa responde 404 e nada muda")
    void deveResponder404_quandoProdutoENaoDaEmpresa() throws Exception {
        outraEmpresa = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
        UUID produto = produto(outraEmpresa, "Zz Estoque Alheio");
        UUID variante = variante(produto, 4, true);

        ajustar(produto, "[" + ajuste(variante, 4, 50) + "]")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").isString());

        assertThat(estoque(variante)).isEqualTo(4);
    }

    @Test
    @DisplayName("RN11 variante que não é do produto responde 404 com mensagem do painel")
    void deveResponder404_quandoVarianteNaoEDoProduto() throws Exception {
        UUID produto = produto(lojaDemo(), "Zz Estoque A");
        UUID alheia = variante(produto(lojaDemo(), "Zz Estoque B"), 4, true);
        variante(produto, 1, true);

        ajustar(produto, "[" + ajuste(alheia, 4, 50) + "]")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Variante não encontrada."));

        assertThat(estoque(alheia)).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = { "[]", "[{\"estoqueNovo\":3}]", "não é json", "{\"varianteId\":\"x\"}" })
    @DisplayName("RN11 lista vazia, ajuste incompleto ou corpo malformado respondem 400 com {erro}")
    void deveResponder400_quandoCorpoInvalido(String corpo) throws Exception {
        UUID produto = produto(lojaDemo(), "Zz Estoque Corpo");
        variante(produto, 1, true);

        ajustar(produto, corpo)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").isString());
    }

    @Test
    @DisplayName("RN19 id de produto malformado no caminho responde 400")
    void deveResponder400_quandoIdMalformado() throws Exception {
        mvc.perform(put("/api/produtos/nao-e-uuid/estoque").contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }

    @Test
    @DisplayName("RN06 estoque novo com casa decimal responde 400 e não grava o valor truncado")
    void deveResponder400_quandoEstoqueNovoNaoEInteiro() throws Exception {
        UUID produto = produto(lojaDemo(), "Zz Estoque Decimal");
        UUID variante = variante(produto, 4, true);

        ajustar(produto, "[{\"varianteId\":\"%s\",\"estoqueAnterior\":4,\"estoqueNovo\":20.5}]".formatted(variante))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Corpo inválido."));

        assertThat(estoque(variante)).isEqualTo(4);
    }
}
