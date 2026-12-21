package app.gestaoIAWpp.produto;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP de {@code GET /api/produtos} e {@code GET /api/produtos/{id}} (CA13, CA14, CA17, CA18; RN12, RN13,
 * RN19): aplicação inteira, SQL real e PostgreSQL via Testcontainers, sobre o seed da Loja Demo (V2 e V11).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ProdutoApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID outraEmpresa() {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
    }

    private UUID produto(UUID empresa, String nome, boolean ativo) {
        return jdbc.queryForObject("INSERT INTO produto (empresa_id, nome, ativo) VALUES (?, ?, ?) RETURNING id",
                UUID.class, empresa, nome, ativo);
    }

    private void variante(UUID produto, String preco, int estoque, boolean ativo) {
        jdbc.update("INSERT INTO variante (produto_id, preco, quantidade_estoque, ativo) VALUES (?, ?::numeric, ?, ?)",
                produto, preco, estoque, ativo);
    }

    private UUID produtoDoSeed(String nome) {
        return jdbc.queryForObject("SELECT id FROM produto WHERE empresa_id = ? AND nome = ?", UUID.class, lojaDemo(),
                nome);
    }

    @Test
    @DisplayName("T53 a página traz 10, a seguinte o resto e a além do fim vem vazia com o total; ordem sem acento")
    void devePaginarOrdenandoPeloNomeSemAcento_quandoHaOnzeProdutos() throws Exception {
        UUID loja = lojaDemo();
        produto(loja, "Zz Abelha", true);
        produto(loja, "Zz Ábaco", true);
        for (int i = 1; i <= 9; i++) {
            produto(loja, "Zz Item 0" + i, true);
        }

        mvc.perform(get("/api/produtos?busca=zz&pagina=0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(0))
                .andExpect(jsonPath("$.totalProdutos").value(11))
                .andExpect(jsonPath("$.produtos", hasSize(10)))
                .andExpect(jsonPath("$.produtos[0].nome").value("Zz Ábaco"))
                .andExpect(jsonPath("$.produtos[1].nome").value("Zz Abelha"))
                .andExpect(jsonPath("$.produtos[9].nome").value("Zz Item 08"));
        mvc.perform(get("/api/produtos?busca=zz&pagina=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos[*].nome", contains("Zz Item 09")));
        mvc.perform(get("/api/produtos?busca=zz&pagina=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos", hasSize(0)))
                .andExpect(jsonPath("$.totalProdutos").value(11));
    }

    @Test
    @DisplayName("T49 a linha traz categoria, opções, variantes ativas, unidades, faixa de preço e situação do seed")
    void deveTrazerOResumoDaLinha_quandoListaProdutoDoSeed() throws Exception {
        mvc.perform(get("/api/produtos?busca=basica"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos", hasSize(1)))
                .andExpect(jsonPath("$.produtos[0].nome").value("Camisa Básica"))
                .andExpect(jsonPath("$.produtos[0].categoria").value("Camisa"))
                .andExpect(jsonPath("$.produtos[0].opcoes", contains("Cor", "Tamanho")))
                .andExpect(jsonPath("$.produtos[0].variantesAtivas").value(3))
                .andExpect(jsonPath("$.produtos[0].unidades").value(20))
                .andExpect(jsonPath("$.produtos[0].precoMinimo").value(49.90))
                .andExpect(jsonPath("$.produtos[0].precoMaximo").value(49.90))
                .andExpect(jsonPath("$.produtos[0].situacao").value("EM_ESTOQUE"));
    }

    @Test
    @DisplayName("CA14 busca pelo valor de opção e filtro por categoria, por 'sem' e a combinação dos dois")
    void deveFiltrarPorBuscaECategoria_quandoCombinaParametros() throws Exception {
        UUID camisa = jdbc.queryForObject("SELECT id FROM categoria WHERE empresa_id = ? AND nome = 'Camisa'",
                UUID.class, lojaDemo());
        produto(lojaDemo(), "Produto Sem Categoria", true);

        mvc.perform(get("/api/produtos?busca=preta"))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Camisa Básica")));
        mvc.perform(get("/api/produtos?categoria=" + camisa))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Camisa Básica", "Camisa Polo")));
        mvc.perform(get("/api/produtos?categoria=sem"))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Produto Sem Categoria")));
        mvc.perform(get("/api/produtos?categoria=" + camisa + "&busca=polo"))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Camisa Polo")))
                .andExpect(jsonPath("$.totalProdutos").value(1));
    }

    @Test
    @DisplayName("CA13/CA17 a aba Esgotados e a de Estoque baixo só trazem ativos; o inativo aparece em Todos como INATIVO")
    void deveTrazerSoAtivosNasAbas_quandoInativoTemPoucoEstoque() throws Exception {
        UUID esgotado = produto(lojaDemo(), "Zz Esgotado", true);
        variante(esgotado, "10.00", 0, true);
        UUID baixo = produto(lojaDemo(), "Zz Baixo", true);
        variante(baixo, "10.00", 3, true);
        UUID inativo = produto(lojaDemo(), "Zz Inativo", false);
        variante(inativo, "10.00", 0, true);

        mvc.perform(get("/api/produtos?busca=zz&situacao=ESGOTADO"))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Zz Esgotado")));
        mvc.perform(get("/api/produtos?busca=zz&situacao=ESTOQUE_BAIXO"))
                .andExpect(jsonPath("$.produtos[*].nome", contains("Zz Baixo")));
        mvc.perform(get("/api/produtos?busca=zz"))
                .andExpect(jsonPath("$.produtos[?(@.nome == 'Zz Inativo')].situacao").value("INATIVO"));
    }

    @Test
    @DisplayName("RN19 o catálogo não traz produto de outra empresa")
    void deveListarSoDaEmpresaAtual_quandoOutraEmpresaTemProdutos() throws Exception {
        produto(outraEmpresa(), "Da Outra Empresa", true);

        mvc.perform(get("/api/produtos?busca=outra"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos[*].nome", not(hasItem("Da Outra Empresa"))));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " " })
    @DisplayName("RN12 categoria vazia ou só espaços vale como ausente: traz todas")
    void deveTrazerTodas_quandoCategoriaEmBranco(String categoria) throws Exception {
        mvc.perform(get("/api/produtos").param("categoria", categoria).param("busca", "basica"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtos[*].nome", contains("Camisa Básica")));
    }

    @ParameterizedTest
    @CsvSource({ "situacao=X", "pagina=-1", "pagina=a", "categoria=nao-e-uuid" })
    @DisplayName("T54 parâmetro inválido responde 400 com mensagem fixa")
    void deveResponder400_quandoParametroInvalido(String consulta) throws Exception {
        mvc.perform(get("/api/produtos?" + consulta))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").isString());
    }

    @Test
    @DisplayName("O detalhe traz opções, valores e todas as variantes na ordem das opções")
    void deveDetalharOProduto_quandoExisteNaEmpresa() throws Exception {
        UUID id = produtoDoSeed("Camisa Básica");

        mvc.perform(get("/api/produtos/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.nome").value("Camisa Básica"))
                .andExpect(jsonPath("$.categoria").value("Camisa"))
                .andExpect(jsonPath("$.ativo").value(true))
                .andExpect(jsonPath("$.versao").value(0))
                .andExpect(jsonPath("$.situacao").value("EM_ESTOQUE"))
                .andExpect(jsonPath("$.unidades").value(20))
                .andExpect(jsonPath("$.opcoes[*].nome", contains("Cor", "Tamanho")))
                .andExpect(jsonPath("$.opcoes[0].valores[*].valor", contains("Preta", "Branca")))
                .andExpect(jsonPath("$.variantes", hasSize(3)))
                .andExpect(jsonPath("$.variantes[0].nome").value("Preta · M"))
                .andExpect(jsonPath("$.variantes[0].estoque").value(12))
                .andExpect(jsonPath("$.variantes[0].valorIds", hasSize(2)))
                .andExpect(jsonPath("$.variantes[0].sku").value(nullValue()));
    }

    @Test
    @DisplayName("CA18 produto inexistente ou de outra empresa responde 404; id malformado, 400")
    void deveResponder404Ou400_quandoProdutoNaoExisteNaEmpresaOuIdMalformado() throws Exception {
        UUID daOutra = produto(outraEmpresa(), "Da Outra Empresa", true);

        mvc.perform(get("/api/produtos/" + daOutra))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Produto não encontrado."));
        mvc.perform(get("/api/produtos/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/produtos/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }
}
