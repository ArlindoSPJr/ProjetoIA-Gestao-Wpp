package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * T63 (D03): a V11 transforma o texto {@code produto.categoria} em categorias por empresa e remove a coluna. Sem
 * contexto Spring: o banco sobe até a V10 com o seed da Loja Demo (textos 'camisa', 'calça', ...), recebe produtos
 * extras e só então a V11 é aplicada.
 */
class CategoriaMigracaoV11IT {

    private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    private static JdbcTemplate jdbc;
    private static UUID lojaDemo;
    private static UUID outraEmpresa;
    private static UUID produtoSemTexto;
    private static UUID produtoComTextoEmBranco;
    private static UUID produtoOutraEmpresa;

    @BeforeAll
    static void migrarComTextosExistentes() {
        POSTGRES.start();
        migrar("10");
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        lojaDemo = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
        outraEmpresa = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento) VALUES ('Outra LTDA', 'Outra', '12345678000195')
                RETURNING id
                """, UUID.class);
        produtoSemTexto = novoProduto(lojaDemo, "Meia sem categoria", null);
        produtoComTextoEmBranco = novoProduto(lojaDemo, "Cinto em branco", "   ");
        // mesmo texto do seed escrito de outro jeito (caixa e espaços): cai na mesma categoria da empresa
        novoProduto(lojaDemo, "Camisa Social", "  CAMISA ");
        produtoOutraEmpresa = novoProduto(outraEmpresa, "Camisa da Outra", "camisa");

        migrar(null);
    }

    @AfterAll
    static void pararBanco() {
        POSTGRES.stop();
    }

    private static void migrar(String alvo) {
        var configuracao = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo");
        if (alvo != null) {
            configuracao.target(alvo);
        }
        configuracao.load().migrate();
    }

    private static UUID novoProduto(UUID empresa, String nome, String categoria) {
        return jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome, categoria) VALUES (?, ?, ?) RETURNING id",
                UUID.class, empresa, nome, categoria);
    }

    private static List<String> produtosDaCategoria(UUID empresa, String nomeCategoria) {
        return jdbc.queryForList("""
                SELECT p.nome FROM produto p JOIN categoria c ON c.empresa_id = p.empresa_id AND c.id = p.categoria_id
                WHERE c.empresa_id = ? AND c.nome = ? ORDER BY p.nome
                """, String.class, empresa, nomeCategoria);
    }

    @Test
    @DisplayName("T63 o texto vira uma categoria com inicial maiúscula, ligada a todos os produtos dele")
    void deveCriarUmaCategoriaPorTexto_quandoProdutosTemOMesmoTexto() {
        assertThat(jdbc.queryForList("SELECT nome FROM categoria WHERE empresa_id = ? ORDER BY nome", String.class,
                lojaDemo)).containsExactly("Acessório", "Calça", "Camisa", "Tênis");

        assertThat(produtosDaCategoria(lojaDemo, "Camisa"))
                .containsExactly("Camisa Básica", "Camisa Polo", "Camisa Social");
        assertThat(produtosDaCategoria(lojaDemo, "Calça"))
                .containsExactly("Calça Jeans Feminina", "Calça Jeans Masculina");
    }

    @Test
    @DisplayName("T63 a chave de unicidade é o nome sem maiúscula, acento e espaços sobrando")
    void deveGuardarNomeNormalizado_quandoCriaCategoriaDoTexto() {
        assertThat(jdbc.queryForObject(
                "SELECT nome_normalizado FROM categoria WHERE empresa_id = ? AND nome = 'Tênis'", String.class,
                lojaDemo)).isEqualTo("tenis");
    }

    @Test
    @DisplayName("T63 produto com texto nulo ou em branco fica sem categoria")
    void deveDeixarSemCategoria_quandoTextoNuloOuEmBranco() {
        List<UUID> semCategoria = jdbc.queryForList(
                "SELECT id FROM produto WHERE empresa_id = ? AND categoria_id IS NULL", UUID.class, lojaDemo);

        assertThat(semCategoria).containsExactlyInAnyOrder(produtoSemTexto, produtoComTextoEmBranco);
    }

    @Test
    @DisplayName("T63 cada empresa ganha as próprias categorias")
    void deveCriarCategoriaPorEmpresa_quandoOutraEmpresaTemOMesmoTexto() {
        assertThat(jdbc.queryForList("SELECT nome FROM categoria WHERE empresa_id = ?", String.class, outraEmpresa))
                .containsExactly("Camisa");
        assertThat(produtosDaCategoria(outraEmpresa, "Camisa")).containsExactly("Camisa da Outra");
    }

    @Test
    @DisplayName("T63 a coluna de texto sai e o produto ganha a versão zerada")
    void deveRemoverColunaDeTexto_quandoMigrationAplicada() {
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_name = 'produto' AND column_name IN ('categoria', 'categoria_id', 'versao')
                """, String.class)).containsExactlyInAnyOrder("categoria_id", "versao");
        assertThat(jdbc.queryForObject("SELECT versao FROM produto WHERE id = ?", Integer.class, produtoOutraEmpresa))
                .isZero();
    }

    @Test
    @DisplayName("T63 a chave estrangeira composta recusa categoria de outra empresa")
    void deveRecusarCategoria_quandoDeOutraEmpresa() {
        UUID categoriaDaDemo = jdbc.queryForObject(
                "SELECT id FROM categoria WHERE empresa_id = ? AND nome = 'Camisa'", UUID.class, lojaDemo);

        assertThatThrownBy(() -> jdbc.update("UPDATE produto SET categoria_id = ? WHERE id = ?", categoriaDaDemo,
                produtoOutraEmpresa)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
