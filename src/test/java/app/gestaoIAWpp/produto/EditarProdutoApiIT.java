package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

/**
 * Contrato HTTP de {@code PUT /api/produtos/{id}} (CA06 a CA11, CA18; RN07 a RN10, RN19): aplicação inteira, SQL real e
 * PostgreSQL via Testcontainers. Não é {@code @Transactional}: o "nada é gravado" só se prova com a transação do serviço
 * desfazendo de verdade. O produto base é "Zz Editar Camisa": Cor (Preta, Areia) x Tamanho (M, G), com Preta·M (14),
 * Preta·G (2), Areia·M (5) e Areia·G (0), versão 4.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EditarProdutoApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    private UUID empresa;
    private UUID produto;
    private UUID cor;
    private UUID tamanho;
    private UUID preta;
    private UUID areia;
    private UUID m;
    private UUID g;
    private UUID pretaM;
    private UUID pretaG;
    private UUID areiaM;
    private UUID areiaG;
    private UUID outraEmpresa;

    @BeforeEach
    void montarProdutoBase() {
        empresa = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
        produto = jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome, descricao, versao) VALUES (?, 'Zz Editar Camisa', 'Algodão', 4) RETURNING id",
                UUID.class, empresa);
        cor = opcao("Cor", 0);
        tamanho = opcao("Tamanho", 1);
        preta = valor(cor, "Preta", 0);
        areia = valor(cor, "Areia", 1);
        m = valor(tamanho, "M", 0);
        g = valor(tamanho, "G", 1);
        pretaM = variante("ZZE-PM", 14, preta, m);
        pretaG = variante("ZZE-PG", 2, preta, g);
        areiaM = variante("ZZE-AM", 5, areia, m);
        areiaG = variante("ZZE-AG", 0, areia, g);
    }

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM carrinho WHERE cliente_id IN (SELECT id FROM cliente WHERE user_id LIKE 'zz-editar%')");
        jdbc.update("DELETE FROM cliente WHERE user_id LIKE 'zz-editar%'");
        jdbc.update("DELETE FROM produto WHERE nome LIKE 'Zz Editar%'");
        if (outraEmpresa != null) {
            jdbc.update("DELETE FROM empresa WHERE id = ?", outraEmpresa);
        }
    }

    private UUID opcao(String nome, int posicao) {
        return jdbc.queryForObject("INSERT INTO opcao (produto_id, nome, posicao) VALUES (?, ?, ?) RETURNING id",
                UUID.class, produto, nome, posicao);
    }

    private UUID valor(UUID opcao, String texto, int posicao) {
        return jdbc.queryForObject("INSERT INTO valor_opcao (opcao_id, valor, posicao) VALUES (?, ?, ?) RETURNING id",
                UUID.class, opcao, texto, posicao);
    }

    private UUID variante(String sku, int estoque, UUID... valores) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO variante (produto_id, sku, preco, quantidade_estoque) VALUES (?, ?, 59.90, ?) RETURNING id
                """, UUID.class, produto, sku, estoque);
        for (UUID valor : valores) {
            jdbc.update("INSERT INTO variante_valor (variante_id, valor_opcao_id) VALUES (?, ?)", id, valor);
        }
        return id;
    }

    /** A variante existente como o modal a manda: o estoque que ele viu e o que quer. */
    private static String v(UUID id, String sku, String preco, int anterior, int estoque, String... valores) {
        return "{\"id\":\"%s\",\"sku\":\"%s\",\"preco\":%s,\"estoque\":%d,\"estoqueAnterior\":%d,\"valores\":[%s]}"
                .formatted(id, sku, preco, estoque, anterior, textos(valores));
    }

    private static String nova(String sku, String preco, int estoque, String... valores) {
        return "{\"sku\":\"%s\",\"preco\":%s,\"estoque\":%d,\"valores\":[%s]}".formatted(sku, preco, estoque,
                textos(valores));
    }

    private static String textos(String... valores) {
        return String.join(",", Arrays.stream(valores).map(t -> "\"" + t + "\"").toList());
    }

    private static String o(UUID id, String nome, String... valores) {
        return "{\"id\":%s,\"nome\":\"%s\",\"valores\":[%s]}".formatted(id == null ? "null" : "\"" + id + "\"", nome,
                String.join(",", Arrays.stream(valores).toList()));
    }

    private static String val(UUID id, String texto) {
        return "{\"id\":%s,\"valor\":\"%s\"}".formatted(id == null ? "null" : "\"" + id + "\"", texto);
    }

    /** As quatro variantes do produto base, sem mudança. */
    private List<String> basicas() {
        return List.of(v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(pretaG, "ZZE-PG", "59.90", 2, 2, "Preta", "G"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"), v(areiaG, "ZZE-AG", "59.90", 0, 0, "Areia", "G"));
    }

    private String opcoesBasicas() {
        return o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "M"), val(g, "G"));
    }

    private static String corpo(int versao, String nome, String opcoes, List<String> variantes) {
        return """
                {"versao":%d,"nome":"%s","descricao":"Algodão","categoriaId":null,"ativo":true,
                 "opcoes":[%s],"variantes":[%s]}
                """.formatted(versao, nome, opcoes, String.join(",", variantes));
    }

    private ResultActions editar(String corpo) throws Exception {
        return mvc.perform(put("/api/produtos/" + produto).contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private int estoque(UUID variante) {
        return jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante);
    }

    private int versao() {
        return jdbc.queryForObject("SELECT versao FROM produto WHERE id = ?", Integer.class, produto);
    }

    private String nomeNoBanco() {
        return jdbc.queryForObject("SELECT nome FROM produto WHERE id = ?", String.class, produto);
    }

    private int contar(String sql) {
        return jdbc.queryForObject(sql, Integer.class, produto);
    }

    private UUID carrinhoComItem(UUID variante, String status) {
        UUID cliente = jdbc.queryForObject("""
                INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id
                """, UUID.class, empresa, "zz-editar-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject("""
                INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, ?) RETURNING id
                """, UUID.class, empresa, cliente, status);
        jdbc.update("INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, 1)", carrinho, variante);
        return carrinho;
    }

    @Test
    @DisplayName("T38 RN10 editar dados com a versão certa devolve o detalhe com a versão + 1 e grava nome e descrição")
    void deveIncrementarAVersao_quandoEdicaoValida() throws Exception {
        editar(corpo(4, "Zz Editar Camisa Nova", opcoesBasicas(), basicas()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Zz Editar Camisa Nova"))
                .andExpect(jsonPath("$.versao").value(5))
                .andExpect(jsonPath("$.variantes", hasSize(4)));

        assertThat(versao()).isEqualTo(5);
        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Camisa Nova");
    }

    @Test
    @DisplayName("T37 CA11 versão diferente da do banco: 409 e nada do segundo atendente é gravado")
    void deveResponder409_quandoVersaoDesatualizada() throws Exception {
        editar(corpo(4, "Zz Editar Primeiro", opcoesBasicas(), basicas())).andExpect(status().isOk());

        editar(corpo(4, "Zz Editar Segundo", opcoesBasicas(), basicas()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value(
                        "Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual."));

        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Primeiro");
        assertThat(versao()).isEqualTo(5);
    }

    @Test
    @DisplayName("T39 CA18 produto de outra empresa ou inexistente: 404; id malformado: 400")
    void deveResponder404_quandoProdutoNaoEDaEmpresa() throws Exception {
        outraEmpresa = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
        UUID alheio = jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome) VALUES (?, 'Zz Editar Alheio') RETURNING id", UUID.class, outraEmpresa);
        String corpo = corpo(0, "Zz Editar Invasor", opcoesBasicas(), basicas());

        mvc.perform(put("/api/produtos/" + alheio).contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/produtos/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/produtos/abc").contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/produtos/" + alheio)).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT nome FROM produto WHERE id = ?", String.class, alheio))
                .isEqualTo("Zz Editar Alheio");
    }

    @Test
    @DisplayName("T27 CA06 valor novo grava as variantes novas com estoque 0 e as antigas mantêm id e estoque")
    void deveCriarAsVariantesNovas_quandoAcrescentaValor() throws Exception {
        String tamanhoComGg = o(tamanho, "Tamanho", val(m, "M"), val(g, "G"), val(null, "GG"));
        List<String> variantes = new ArrayList<>(basicas());
        variantes.add(nova("ZZE-PGG", "64.90", 0, "Preta", "GG"));
        variantes.add(nova("ZZE-AGG", "64.90", 0, "Areia", "GG"));

        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + "," + tamanhoComGg,
                variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes", hasSize(6)))
                .andExpect(jsonPath("$.variantes[*].nome").value(containsInAnyOrder("Preta · M", "Preta · G", "Areia · M",
                        "Areia · G", "Preta · GG", "Areia · GG")))
                .andExpect(jsonPath("$.opcoes[1].valores[*].valor").value(org.hamcrest.Matchers.contains("M", "G", "GG")));

        assertThat(estoque(pretaM)).isEqualTo(14);
        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ? AND quantidade_estoque = 0")).isEqualTo(3);
        assertThat(contar("SELECT count(*) FROM variante_valor vv JOIN variante v ON v.id = vv.variante_id WHERE v.produto_id = ?"))
                .isEqualTo(12);
    }

    @Test
    @DisplayName("T28 CA07 opção nova com valor para as existentes: elas mantêm id e estoque e ganham o valor")
    void deveLigarOValorNovoAsExistentes_quandoAcrescentaOpcao() throws Exception {
        List<String> variantes = List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M", "Algodão"),
                v(pretaG, "ZZE-PG", "59.90", 2, 2, "Preta", "G", "Algodão"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M", "Algodão"),
                v(areiaG, "ZZE-AG", "59.90", 0, 0, "Areia", "G", "Algodão"));

        editar(corpo(4, "Zz Editar Camisa", opcoesBasicas() + "," + o(null, "Tecido", val(null, "Algodão")), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[*].nome").value(containsInAnyOrder("Preta · M · Algodão",
                        "Preta · G · Algodão", "Areia · M · Algodão", "Areia · G · Algodão")))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].estoque".formatted(pretaM)).value(14));

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(4);
    }

    @Test
    @DisplayName("T31 renomear opção e valor mantém os ids e as variantes")
    void deveManterOsIds_quandoRenomeia() throws Exception {
        List<String> variantes = List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preto", "M"), v(pretaG, "ZZE-PG", "59.90", 2, 2, "Preto", "G"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"), v(areiaG, "ZZE-AG", "59.90", 0, 0, "Areia", "G"));

        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cores", val(preta, "Preto"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "M"), val(g, "G")), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.opcoes[0].id").value(cor.toString()))
                .andExpect(jsonPath("$.opcoes[0].nome").value("Cores"))
                .andExpect(jsonPath("$.opcoes[0].valores[0].id").value(preta.toString()))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].nome".formatted(pretaM)).value("Preto · M"));

        assertThat(jdbc.queryForObject("SELECT valor FROM valor_opcao WHERE id = ?", String.class, preta)).isEqualTo("Preto");
    }

    @Test
    @DisplayName("RN07 RN08 exclusão junto com renomear o produto, mudar preço e criar variante grava tudo")
    void deveGravarTudo_quandoExcluiValorERenomeiaECriaNoMesmoPut() throws Exception {
        String tamanhoNovo = o(tamanho, "Tamanho", val(m, "M"), val(null, "GG"));
        List<String> variantes = List.of(
                v(pretaM, "ZZE-PM", "70.00", 14, 14, "Preta", "M"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"),
                nova("ZZE-PGG", "64.90", 0, "Preta", "GG"));

        editar(corpo(4, "Zz Editar Camisa Nova", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + "," + tamanhoNovo,
                variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Zz Editar Camisa Nova"))
                .andExpect(jsonPath("$.variantes", hasSize(3)));

        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Camisa Nova");
        assertThat(jdbc.queryForObject("SELECT preco FROM variante WHERE id = ?", java.math.BigDecimal.class, pretaM))
                .isEqualByComparingTo("70.00");
        assertThat(contar("SELECT count(*) FROM valor_opcao WHERE opcao_id IN (SELECT id FROM opcao WHERE produto_id = ?)"))
                .isEqualTo(4);
        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(3);
    }

    @Test
    @DisplayName("RN07 trocar os nomes de dois valores, e de duas opções, na mesma edição")
    void deveTrocarOsNomes_quandoDoisValoresEDuasOpcoesTrocamDeNome() throws Exception {
        List<String> variantes = List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Areia", "M"), v(pretaG, "ZZE-PG", "59.90", 2, 2, "Areia", "G"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Preta", "M"), v(areiaG, "ZZE-AG", "59.90", 0, 0, "Preta", "G"));

        editar(corpo(4, "Zz Editar Camisa", o(cor, "Tamanho", val(preta, "Areia"), val(areia, "Preta")) + ","
                + o(tamanho, "Cor", val(m, "M"), val(g, "G")), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].nome".formatted(pretaM)).value("Areia · M"));

        assertThat(jdbc.queryForObject("SELECT valor FROM valor_opcao WHERE id = ?", String.class, preta)).isEqualTo("Areia");
        assertThat(jdbc.queryForObject("SELECT valor FROM valor_opcao WHERE id = ?", String.class, areia)).isEqualTo("Preta");
    }

    @Test
    @DisplayName("RN07 renomear um valor e reaproveitar o nome antigo num valor novo na mesma edição")
    void deveAceitar_quandoUmValorGanhaONomeAntigoDeOutroQueFoiRenomeado() throws Exception {
        List<String> variantes = new ArrayList<>(basicas());
        variantes.set(0, v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "MM"));
        variantes.set(2, v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "MM"));
        variantes.add(nova("ZZE-PNOVO", "64.90", 0, "Preta", "M"));

        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "MM"), val(g, "G"), val(null, "M")), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes", hasSize(5)));

        assertThat(jdbc.queryForObject("SELECT valor FROM valor_opcao WHERE id = ?", String.class, m)).isEqualTo("MM");
    }

    @Test
    @DisplayName("T30 opção com um único valor é excluída e as variantes perdem o valor; com vários valores é 400")
    void deveExcluirAOpcaoComUmValor_eRecusarAComVarios() throws Exception {
        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")), List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Remova os valores da opção Tamanho antes de excluí-la."));
        assertThat(contar("SELECT count(*) FROM opcao WHERE produto_id = ?")).isEqualTo(2);

        // com uma opção de um valor só, ela sai sem recusa: primeiro reduz Tamanho a um valor, depois a exclui
        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "M")), List.of(
                        v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"))))
                .andExpect(status().isOk());
        editar(corpo(5, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")), List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.opcoes", hasSize(1)))
                .andExpect(jsonPath("$.variantes[*].nome").value(containsInAnyOrder("Preta", "Areia")));

        assertThat(contar("SELECT count(*) FROM opcao WHERE produto_id = ?")).isEqualTo(1);
        assertThat(contar("SELECT count(*) FROM variante_valor vv JOIN variante v ON v.id = vv.variante_id WHERE v.produto_id = ?"))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("T32 CA08 variante que nunca foi a carrinho é apagada com o valor dela")
    void deveApagarAVarianteESeuValor_quandoNuncaFoiACarrinho() throws Exception {
        // sai o valor G: Preta·G e Areia·G saem juntas
        editar(corpo(4, "Zz Editar Camisa", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "M")), List.of(
                        v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes", hasSize(2)));

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM valor_opcao WHERE id = ?", Integer.class, g)).isZero();
    }

    @Test
    @DisplayName("T33 CA08 variante (ou valor) que já foi a carrinho: 409 com o nome e nada é gravado, nem as outras exclusões")
    void deveResponder409ENadaGravar_quandoVarianteExcluidaJaFoiACarrinho() throws Exception {
        carrinhoComItem(pretaG, "CONVERTIDO");

        // tira o valor G (Preta·G e Areia·G) e muda o nome do produto: Preta·G já foi vendida, então nada vale
        editar(corpo(4, "Zz Editar Mudou", o(cor, "Cor", val(preta, "Preta"), val(areia, "Areia")) + ","
                + o(tamanho, "Tamanho", val(m, "M")), List.of(
                        v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Preta · G já foi vendida; desative-a em vez de excluir."));

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM valor_opcao WHERE id = ?", Integer.class, g)).isEqualTo(1);
        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Camisa");
        assertThat(versao()).isEqualTo(4);
    }

    @Test
    @DisplayName("RN08 D09 variante que já foi a carrinho não pode ser religada a outra combinação: 409 e nada é gravado")
    void deveResponder409_quandoVarianteVendidaMudaDeCombinacao() throws Exception {
        carrinhoComItem(pretaG, "CONVERTIDO");

        editar(corpo(4, "Zz Editar Mudou", opcoesBasicas(), List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(pretaG, "ZZE-PG", "59.90", 2, 2, "Areia", "G"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Preta · G já foi vendida; desative-a em vez de excluir."));

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(4);
        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Camisa");
    }

    @Test
    @DisplayName("RN08 variante nunca vendida que muda de combinação: a antiga é apagada e nasce outra, com o estoque do formulário")
    void deveApagarANascerOutra_quandoVarianteNuncaVendidaMudaDeCombinacao() throws Exception {
        editar(corpo(4, "Zz Editar Camisa", opcoesBasicas(), List.of(
                v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(pretaG, "ZZE-PG", "59.90", 2, 2, "Areia", "G"),
                v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes", hasSize(3)))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')]".formatted(pretaG)).isEmpty());

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ? AND id = '%s'".formatted(pretaG))).isZero();
        assertThat(contar("""
                SELECT v.quantidade_estoque FROM variante v
                JOIN variante_valor a ON a.variante_id = v.id AND a.valor_opcao_id = '%s'
                JOIN variante_valor b ON b.variante_id = v.id AND b.valor_opcao_id = '%s'
                WHERE v.produto_id = ?""".formatted(areia, g))).isEqualTo(2);
    }

    @Test
    @DisplayName("D09 carrinho que ainda não commitou o item da variante a excluir: o PUT espera e responde 409, não 500")
    void deveResponder409_quandoUmCarrinhoAdicionaAVarianteEnquantoOPutExclui() throws Exception {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "zz-editar-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject("INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection conexao = dataSource.getConnection()) {
            conexao.setAutoCommit(false);
            try (PreparedStatement insert = conexao.prepareStatement(
                    "INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, 1)")) {
                insert.setObject(1, carrinho);
                insert.setObject(2, pretaG);
                insert.executeUpdate();
            }
            // o item de Preta·G ainda não foi commitado: a leitura do PUT não o enxerga, mas o lock da variante o espera
            Future<Integer> put = executor.submit(() -> editar(corpo(4, "Zz Editar Camisa", opcoesBasicas(), List.of(
                    v(pretaM, "ZZE-PM", "59.90", 14, 14, "Preta", "M"), v(areiaM, "ZZE-AM", "59.90", 5, 5, "Areia", "M"),
                    v(areiaG, "ZZE-AG", "59.90", 0, 0, "Areia", "G")))).andReturn().getResponse().getStatus());
            Thread.sleep(1500);
            conexao.commit();

            assertThat(put.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        } finally {
            executor.shutdownNow();
        }

        assertThat(contar("SELECT count(*) FROM variante WHERE produto_id = ?")).isEqualTo(4);
    }

    @Test
    @DisplayName("T34 CA09 salvar só o preço não regrava o estoque: o que o carrinho baixou no meio continua")
    void deveManterOEstoqueDoBanco_quandoSoOPrecoMudou() throws Exception {
        // o modal viu 14; um cliente adicionou 1 ao carrinho (13) antes de o atendente salvar
        jdbc.update("UPDATE variante SET quantidade_estoque = 13 WHERE id = ?", pretaM);
        List<String> variantes = new ArrayList<>(basicas());
        variantes.set(0, v(pretaM, "ZZE-PM", "64.90", 14, 14, "Preta", "M"));

        editar(corpo(4, "Zz Editar Camisa", opcoesBasicas(), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].estoque".formatted(pretaM)).value(13))
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].preco".formatted(pretaM)).value(64.9));

        assertThat(estoque(pretaM)).isEqualTo(13);
        assertThat(jdbc.queryForObject("SELECT preco FROM variante WHERE id = ?", java.math.BigDecimal.class, pretaM))
                .isEqualByComparingTo("64.90");
    }

    @Test
    @DisplayName("T36 estoque mudado pelo atendente e ainda igual ao que ele viu é gravado")
    void deveGravarOEstoque_quandoSemConflito() throws Exception {
        List<String> variantes = new ArrayList<>(basicas());
        variantes.set(0, v(pretaM, "ZZE-PM", "59.90", 14, 20, "Preta", "M"));

        editar(corpo(4, "Zz Editar Camisa", opcoesBasicas(), variantes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[?(@.id == '%s')].estoque".formatted(pretaM)).value(20));

        assertThat(estoque(pretaM)).isEqualTo(20);
    }

    @Test
    @DisplayName("T35 CA10 estoque alterado no meio da edição: 409 e nada é gravado, nem o preço, o nome ou a versão")
    void deveDesfazerTudo_quandoEstoqueMudouNoMeio() throws Exception {
        jdbc.update("UPDATE variante SET quantidade_estoque = 13 WHERE id = ?", pretaM);
        List<String> variantes = new ArrayList<>(basicas());
        variantes.set(0, v(pretaM, "ZZE-PM", "64.90", 14, 20, "Preta", "M"));

        editar(corpo(4, "Zz Editar Mudou", opcoesBasicas(), variantes))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("O estoque de Preta · M mudou enquanto você editava (agora 13)."));

        assertThat(estoque(pretaM)).isEqualTo(13);
        assertThat(nomeNoBanco()).isEqualTo("Zz Editar Camisa");
        assertThat(versao()).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT preco FROM variante WHERE id = ?", java.math.BigDecimal.class, pretaM))
                .isEqualByComparingTo("59.90");
    }

    @Test
    @DisplayName("T26 editar mantém o próprio SKU e recusa o de variante de outro produto")
    void deveRecusarSkuDeOutroProduto_eAceitarOProprio() throws Exception {
        UUID outro = jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome) VALUES (?, 'Zz Editar Outro') RETURNING id", UUID.class, empresa);
        jdbc.update("INSERT INTO variante (produto_id, sku, preco, quantidade_estoque) VALUES (?, 'ZZE-OUTRO', 10, 1)", outro);
        editar(corpo(4, "Zz Editar Camisa", opcoesBasicas(), basicas())).andExpect(status().isOk());
        List<String> variantes = new ArrayList<>(basicas());
        variantes.set(1, v(pretaG, "zze-outro", "59.90", 2, 2, "Preta", "G"));

        editar(corpo(5, "Zz Editar Camisa", opcoesBasicas(), variantes))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("O SKU zze-outro já é usado por Zz Editar Outro."));
    }
}
