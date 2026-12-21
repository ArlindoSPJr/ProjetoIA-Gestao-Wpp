package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Contrato HTTP de {@code POST /api/produtos} (CA05, CA18; RN03 a RN06, RN19): aplicação inteira, SQL real e
 * PostgreSQL via Testcontainers. Não é {@code @Transactional}, para provar o que foi (ou não foi) gravado de verdade.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CriarProdutoApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProdutoService produtoDoBot;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    DataSource dataSource;

    private UUID outraEmpresa;

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM produto WHERE nome LIKE 'Zz Criar%'");
        jdbc.update("DELETE FROM categoria WHERE nome LIKE 'Zz Criar%'");
        if (outraEmpresa != null) {
            jdbc.update("DELETE FROM categoria WHERE empresa_id = ?", outraEmpresa);
            jdbc.update("DELETE FROM empresa WHERE id = ?", outraEmpresa);
        }
    }

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private ResultActions criar(String corpo) throws Exception {
        return mvc.perform(post("/api/produtos").contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private int produtosChamados(String nome) {
        return jdbc.queryForObject("SELECT count(*) FROM produto WHERE nome = ?", Integer.class, nome);
    }

    @Test
    @DisplayName("T12 CA05 produto simples: 201, aparece no catálogo como EM_ESTOQUE com 1 variante e 20 unidades e o bot o acha")
    void deveCriarProdutoSimples_quandoSemOpcoes() throws Exception {
        UUID categoria = jdbc.queryForObject(
                "INSERT INTO categoria (empresa_id, nome, nome_normalizado) VALUES (?, 'Zz Criar Regatas', 'zz criar regatas') RETURNING id",
                UUID.class, lojaDemo());
        String corpo = """
                {"nome":"Zz Criar Regata","descricao":"Secagem rápida","categoriaId":"%s",
                 "opcoes":[],"variantes":[{"sku":"ZZC-01","preco":49.90,"estoque":20,"valores":[]}]}
                """.formatted(categoria);

        criar(corpo)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nome").value("Zz Criar Regata"))
                .andExpect(jsonPath("$.versao").value(0))
                .andExpect(jsonPath("$.situacao").value("EM_ESTOQUE"))
                .andExpect(jsonPath("$.categoria").value("Zz Criar Regatas"))
                .andExpect(jsonPath("$.unidades").value(20))
                .andExpect(jsonPath("$.variantes", hasSize(1)));

        mvc.perform(get("/api/produtos").param("busca", "Zz Criar Regata"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProdutos").value(1))
                .andExpect(jsonPath("$.produtos[0].situacao").value("EM_ESTOQUE"))
                .andExpect(jsonPath("$.produtos[0].variantesAtivas").value(1))
                .andExpect(jsonPath("$.produtos[0].unidades").value(20));
        assertThat(produtoDoBot.buscar(lojaDemo(), "Zz Criar Regata").produtos()).hasSize(1);
    }

    @Test
    @DisplayName("T12 produto com opções grava opções, valores e a ligação de cada variante com os seus valores")
    void deveGravarOpcoesEValores_quandoProdutoComVariantes() throws Exception {
        String corpo = """
                {"nome":"Zz Criar Camisa","opcoes":[{"nome":"Cor","valores":["Preta","Branca"]},{"nome":"Tamanho","valores":["M"]}],
                 "variantes":[{"preco":59.90,"estoque":5,"valores":["Preta","M"]},{"preco":59.90,"estoque":7,"valores":["branca","M"]}]}
                """;

        String id = criar(corpo)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.opcoes", hasSize(2)))
                .andExpect(jsonPath("$.variantes[*].nome").value(org.hamcrest.Matchers.containsInAnyOrder("Preta · M", "Branca · M")))
                .andReturn().getResponse().getContentAsString();

        UUID produto = UUID.fromString(com.jayway.jsonpath.JsonPath.read(id, "$.id"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM opcao WHERE produto_id = ?", Integer.class, produto)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM valor_opcao vo JOIN opcao o ON o.id = vo.opcao_id WHERE o.produto_id = ?",
                Integer.class, produto)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM variante_valor vv JOIN variante v ON v.id = vv.variante_id WHERE v.produto_id = ?
                """, Integer.class, produto)).isEqualTo(4);
    }

    @Test
    @DisplayName("T15 CA18 categoria de outra empresa responde 400 e nada é gravado")
    void deveResponder400_quandoCategoriaEDeOutraEmpresa() throws Exception {
        outraEmpresa = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
        UUID alheia = jdbc.queryForObject(
                "INSERT INTO categoria (empresa_id, nome, nome_normalizado) VALUES (?, 'Zz Criar Alheia', 'zz criar alheia') RETURNING id",
                UUID.class, outraEmpresa);
        String corpo = """
                {"nome":"Zz Criar Alheio","categoriaId":"%s","opcoes":[],"variantes":[{"preco":10,"estoque":1,"valores":[]}]}
                """.formatted(alheia);

        criar(corpo).andExpect(status().isBadRequest()).andExpect(jsonPath("$.erro").value("Categoria não encontrada."));

        assertThat(produtosChamados("Zz Criar Alheio")).isZero();
    }

    @Test
    @DisplayName("T26 SKU já usado por outro produto da empresa responde 409 com o nome e nada é gravado")
    void deveResponder409_quandoSkuJaUsadoNaEmpresa() throws Exception {
        criar("""
                {"nome":"Zz Criar Primeiro","opcoes":[],"variantes":[{"sku":"ZZC-DUP","preco":10,"estoque":1,"valores":[]}]}
                """).andExpect(status().isCreated());

        criar("""
                {"nome":"Zz Criar Segundo","opcoes":[],"variantes":[{"sku":" zzc-dup ","preco":10,"estoque":1,"valores":[]}]}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("O SKU zzc-dup já é usado por Zz Criar Primeiro."));

        assertThat(produtosChamados("Zz Criar Segundo")).isZero();
    }

    @Test
    @DisplayName("T26 o mesmo SKU em outra empresa não conflita")
    void deveAceitar_quandoMesmoSkuEmOutraEmpresa() throws Exception {
        outraEmpresa = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
        UUID produto = jdbc.queryForObject("INSERT INTO produto (empresa_id, nome) VALUES (?, 'Zz Criar De Outra') RETURNING id",
                UUID.class, outraEmpresa);
        jdbc.update("INSERT INTO variante (produto_id, sku, preco, quantidade_estoque) VALUES (?, 'ZZC-OUTRA', 10, 1)", produto);

        criar("""
                {"nome":"Zz Criar Meu","opcoes":[],"variantes":[{"sku":"ZZC-OUTRA","preco":10,"estoque":1,"valores":[]}]}
                """).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("RN04 dado inválido responde 400 com a mensagem e corpo malformado responde 400 Corpo inválido")
    void deveResponder400_quandoDadoInvalidoOuCorpoMalformado() throws Exception {
        criar("""
                {"nome":"Zz Criar Invalido","opcoes":[],"variantes":[{"preco":0,"estoque":1,"valores":[]}]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.erro").isString());
        criar("{\"nome\":").andExpect(status().isBadRequest()).andExpect(jsonPath("$.erro").value("Corpo inválido."));

        assertThat(produtosChamados("Zz Criar Invalido")).isZero();
    }

    @Test
    @DisplayName("T25 estoque que não é inteiro responde 400 e nada é gravado (o Jackson o truncaria)")
    void deveResponder400_quandoEstoqueNaoEInteiro() throws Exception {
        criar("""
                {"nome":"Zz Criar Fracionado","opcoes":[],"variantes":[{"preco":10,"estoque":20.5,"valores":[]}]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.erro").isString());

        assertThat(produtosChamados("Zz Criar Fracionado")).isZero();
    }

    @Test
    @DisplayName("T12 o grafo é gravado em cascata: um INSERT por produto, opção, valor e variante")
    void deveInserirOGrafoEmCascata_quandoProdutoComOpcoes() throws Exception {
        Statistics estatisticas = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        estatisticas.clear();
        String corpo = """
                {"nome":"Zz Criar Camisa","opcoes":[{"nome":"Cor","valores":["Preta","Branca"]},{"nome":"Tamanho","valores":["M"]}],
                 "variantes":[{"preco":59.90,"estoque":5,"valores":["Preta","M"]},{"preco":59.90,"estoque":7,"valores":["Branca","M"]}]}
                """;

        criar(corpo).andExpect(status().isCreated());

        assertThat(inseridas(estatisticas, Produto.class)).isEqualTo(1);
        assertThat(inseridas(estatisticas, Opcao.class)).isEqualTo(2);
        assertThat(inseridas(estatisticas, ValorOpcao.class)).isEqualTo(3);
        assertThat(inseridas(estatisticas, Variante.class)).isEqualTo(2);
    }

    private static long inseridas(Statistics estatisticas, Class<?> entidade) {
        return estatisticas.getEntityStatistics(entidade.getName()).getInsertCount();
    }

    @Test
    @DisplayName("RN03 categoria apagada por outra transação durante o salvamento: 400 'Categoria não encontrada.', sem 500 e sem produto")
    void deveResponder400_quandoACategoriaEApagadaEnquantoOProdutoESalvo() throws Exception {
        UUID categoria = jdbc.queryForObject(
                "INSERT INTO categoria (empresa_id, nome, nome_normalizado) VALUES (?, 'Zz Criar Apagada', 'zz criar apagada') RETURNING id",
                UUID.class, lojaDemo());
        String corpo = """
                {"nome":"Zz Criar Corrida","categoriaId":"%s","opcoes":[],"variantes":[{"preco":10,"estoque":1,"valores":[]}]}
                """.formatted(categoria);

        try (Connection apagador = dataSource.getConnection()) {
            apagador.setAutoCommit(false);
            try (var apagar = apagador.prepareStatement("DELETE FROM categoria WHERE id = ?")) {
                apagar.setObject(1, categoria);
                apagar.executeUpdate();
            }
            CompletableFuture<MvcResult> requisicao = CompletableFuture.supplyAsync(() -> {
                try {
                    return criar(corpo).andReturn();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            esperarUmaConsultaBloqueada();
            apagador.commit();

            MvcResult resultado = requisicao.get(20, TimeUnit.SECONDS);
            assertThat(resultado.getResponse().getStatus()).isEqualTo(400);
            assertThat(resultado.getResponse().getContentAsString()).contains("Categoria não encontrada.");
        }
        assertThat(produtosChamados("Zz Criar Corrida")).isZero();
    }

    /** Espera (até 10 s) a requisição ficar parada esperando o lock da linha que o outro lado apagou. */
    private void esperarUmaConsultaBloqueada() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Integer esperando = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND datname = current_database()",
                    Integer.class);
            if (esperando != null && esperando > 0) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("a requisição não ficou esperando o lock da categoria");
    }
}
