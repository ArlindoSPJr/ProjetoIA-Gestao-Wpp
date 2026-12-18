package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP de {@code /api/categorias} (CA01-CA03, CA18; RN01, RN02, RN19): aplicação inteira, SQL real e PostgreSQL
 * via Testcontainers. O seed da Loja Demo já traz as categorias Acessório, Calça, Camisa e Tênis (V11). O MockMvc roda
 * na thread do teste, então o JDBC do teste e o controller enxergam os mesmos dados e tudo reverte no fim.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CategoriaApiIT {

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

    private UUID categoria(UUID empresa, String nome) {
        return jdbc.queryForObject("""
                INSERT INTO categoria (empresa_id, nome, nome_normalizado) VALUES (?, ?, ?) RETURNING id
                """, UUID.class, empresa, nome, Normalizacao.chave(nome));
    }

    private void produto(UUID empresa, String nome, UUID categoria, boolean ativo) {
        jdbc.update("INSERT INTO produto (empresa_id, nome, categoria_id, ativo) VALUES (?, ?, ?, ?)", empresa, nome,
                categoria, ativo);
    }

    private ResultActions enviar(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder metodo,
            String corpo) throws Exception {
        return mvc.perform(metodo.contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    @DisplayName("T09 a lista traz a quantidade de produtos ativos e inativos, em ordem alfabética sem acento")
    void deveListarComQuantidadeDeProdutos_quandoCategoriaTemProdutosAtivosEInativos() throws Exception {
        UUID loja = lojaDemo();
        UUID bolsas = categoria(loja, "Bolsas");
        categoria(loja, "Ábaco");
        produto(loja, "Bolsa A", bolsas, true);
        produto(loja, "Bolsa B", bolsas, true);
        produto(loja, "Bolsa C", bolsas, false);

        mvc.perform(get("/api/categorias"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].nome", contains("Ábaco", "Acessório", "Bolsas", "Calça", "Camisa", "Tênis")))
                .andExpect(jsonPath("$[?(@.nome == 'Bolsas')].quantidadeProdutos").value(3))
                .andExpect(jsonPath("$[?(@.nome == 'Ábaco')].quantidadeProdutos").value(0))
                .andExpect(jsonPath("$[?(@.nome == 'Camisa')].quantidadeProdutos").value(2));
    }

    @Test
    @DisplayName("CA18 a lista não traz categoria de outra empresa")
    void deveListarSoDaEmpresaAtual_quandoOutraEmpresaTemCategorias() throws Exception {
        categoria(outraEmpresa(), "Da Outra");

        mvc.perform(get("/api/categorias"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.nome == 'Da Outra')]", hasSize(0)));
    }

    @Test
    @DisplayName("CA01 criar com espaços nas pontas e descrição vazia responde 201 com 0 produtos")
    void deveCriarCategoria_quandoNomeComEspacosEDescricaoVazia() throws Exception {
        enviar(post("/api/categorias"), "{\"nome\":\"  Camisetas \",\"descricao\":\"\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nome").value("Camisetas"))
                .andExpect(jsonPath("$.descricao").value(nullValue()))
                .andExpect(jsonPath("$.quantidadeProdutos").value(0));

        assertThat(jdbc.queryForObject("SELECT nome_normalizado FROM categoria WHERE nome = 'Camisetas'", String.class))
                .isEqualTo("camisetas");
    }

    @Test
    @DisplayName("CA02 criar com nome que só difere por acento e caixa responde 409 com o nome existente")
    void deveResponder409_quandoCriaNomeQueSoDifereDeAcentoECaixa() throws Exception {
        enviar(post("/api/categorias"), "{\"nome\":\"CAMÍSA\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Já existe a categoria “Camisa”."));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM categoria WHERE empresa_id = ?", Integer.class, lojaDemo()))
                .isEqualTo(4);
    }

    @Test
    @DisplayName("RN01 nome vazio responde 400 com a mensagem do erro")
    void deveResponder400_quandoNomeVazio() throws Exception {
        enviar(post("/api/categorias"), "{\"nome\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Informe o nome da categoria."));
    }

    @Test
    @DisplayName("Corpo que não é JSON responde 400 sem repetir o que o cliente mandou")
    void deveResponder400_quandoCorpoMalformado() throws Exception {
        enviar(post("/api/categorias"), "{nome")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Corpo inválido."));
    }

    @Test
    @DisplayName("CA02 renomear a própria categoria só na caixa responde 200 e devolve a quantidade de produtos")
    void deveEditarCategoria_quandoSoMudaACaixaDoProprioNome() throws Exception {
        UUID loja = lojaDemo();
        UUID camisa = jdbc.queryForObject("SELECT id FROM categoria WHERE empresa_id = ? AND nome = 'Camisa'",
                UUID.class, loja);

        enviar(put("/api/categorias/{id}", camisa), "{\"nome\":\"CAMISA\",\"descricao\":\"De algodão\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("CAMISA"))
                .andExpect(jsonPath("$.descricao").value("De algodão"))
                .andExpect(jsonPath("$.quantidadeProdutos").value(2));
    }

    @Test
    @DisplayName("CA02 renomear para o nome de outra categoria responde 409 e nada muda")
    void deveResponder409_quandoRenomeiaParaNomeDeOutraCategoria() throws Exception {
        UUID loja = lojaDemo();
        UUID calca = jdbc.queryForObject("SELECT id FROM categoria WHERE empresa_id = ? AND nome = 'Calça'", UUID.class,
                loja);

        enviar(put("/api/categorias/{id}", calca), "{\"nome\":\"camisa\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Já existe a categoria “Camisa”."));

        assertThat(jdbc.queryForObject("SELECT nome FROM categoria WHERE id = ?", String.class, calca))
                .isEqualTo("Calça");
    }

    @Test
    @DisplayName("T07 editar categoria que não existe responde 404")
    void deveResponder404_quandoEditaCategoriaInexistente() throws Exception {
        enviar(put("/api/categorias/{id}", UUID.randomUUID()), "{\"nome\":\"Qualquer\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Categoria não encontrada."));
    }

    @Test
    @DisplayName("T10 editar e apagar categoria de outra empresa respondem 404 e nada muda")
    void deveResponder404_quandoCategoriaEDeOutraEmpresa() throws Exception {
        UUID dela = categoria(outraEmpresa(), "Da Outra");

        enviar(put("/api/categorias/{id}", dela), "{\"nome\":\"Invadida\"}").andExpect(status().isNotFound());
        mvc.perform(delete("/api/categorias/{id}", dela)).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT nome FROM categoria WHERE id = ?", String.class, dela))
                .isEqualTo("Da Outra");
    }

    @Test
    @DisplayName("T08 apagar categoria com produtos responde 204 e deixa os produtos sem categoria")
    void deveApagarCategoriaEDeixarProdutosSemCategoria_quandoCategoriaTemProdutos() throws Exception {
        UUID loja = lojaDemo();
        UUID camisa = jdbc.queryForObject("SELECT id FROM categoria WHERE empresa_id = ? AND nome = 'Camisa'",
                UUID.class, loja);
        produto(loja, "Camisa Social", camisa, false);
        int produtosAntes = jdbc.queryForObject("SELECT count(*) FROM produto WHERE empresa_id = ?", Integer.class, loja);

        mvc.perform(delete("/api/categorias/{id}", camisa)).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM categoria WHERE id = ?", Integer.class, camisa)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM produto WHERE empresa_id = ? AND nome LIKE 'Camisa%' AND categoria_id IS NULL
                """, Integer.class, loja)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM produto WHERE empresa_id = ?", Integer.class, loja))
                .isEqualTo(produtosAntes);
    }

    @Test
    @DisplayName("Id malformado no caminho responde 400")
    void deveResponder400_quandoIdMalformado() throws Exception {
        mvc.perform(delete("/api/categorias/{id}", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }
}
