package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * D05: o Hibernate nunca regrava {@code variante.quantidade_estoque} nem {@code produto.versao}. Sem isso, salvar uma
 * variante lida antes de um "adicionar ao carrinho" apagaria a baixa do estoque.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VarianteMapeamentoIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transacao;

    @Autowired
    ProdutoRepository produtos;

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM produto WHERE nome = 'Zz Mapeamento'");
    }

    @Test
    @DisplayName("D05 mudar o preço de uma variante lida não regrava o estoque nem a versão que mudaram por fora")
    void naoDeveRegravarEstoqueNemVersao_quandoOHibernateSalvaOutraColuna() {
        UUID empresa = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
        UUID produto = jdbc.queryForObject(
                "INSERT INTO produto (empresa_id, nome, versao) VALUES (?, 'Zz Mapeamento', 4) RETURNING id", UUID.class, empresa);
        UUID variante = jdbc.queryForObject(
                "INSERT INTO variante (produto_id, preco, quantidade_estoque) VALUES (?, 10.00, 14) RETURNING id",
                UUID.class, produto);

        transacao.executeWithoutResult(status -> {
            Produto lido = produtos.detalheDaEmpresa(empresa, produto).orElseThrow();
            // outro cliente baixa o estoque e outro atendente salva, depois da leitura
            jdbc.update("UPDATE variante SET quantidade_estoque = 13 WHERE id = ?", variante);
            jdbc.update("UPDATE produto SET versao = 5 WHERE id = ?", produto);
            Variante daLeitura = lido.getVariantes().iterator().next();
            daLeitura.atualizar(null, new BigDecimal("11.00"), true, daLeitura.getValores());
            lido.atualizar("Zz Mapeamento", "mudou", null, true);
            produtos.flush();
        });

        assertThat(jdbc.queryForObject("SELECT preco FROM variante WHERE id = ?", BigDecimal.class, variante))
                .isEqualByComparingTo("11.00");
        assertThat(jdbc.queryForObject("SELECT descricao FROM produto WHERE id = ?", String.class, produto)).isEqualTo("mudou");
        assertThat(jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante))
                .isEqualTo(13);
        assertThat(jdbc.queryForObject("SELECT versao FROM produto WHERE id = ?", Integer.class, produto)).isEqualTo(5);
    }
}
