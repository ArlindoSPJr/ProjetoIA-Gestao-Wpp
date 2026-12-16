package app.gestaoIAWpp.carrinho;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP de {@code GET /api/carrinhos?clienteId=} (RN04a, RN12, RN13, CA19, T08): aplicação inteira, SQL real e
 * PostgreSQL via Testcontainers. O MockMvc roda na thread do teste, então o JDBC do teste e o controller enxergam os
 * mesmos dados e tudo reverte no fim ({@code @Transactional}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CarrinhoApiIT {

    private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID outraEmpresa() {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Outra LTDA', 'Outra', ?) RETURNING id
                """, UUID.class, DOCUMENTO_OUTRA_EMPRESA);
    }

    private UUID cliente(UUID empresa) {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    /** Variante da Camisa Básica (49,90) pelo estoque do seed: 12 = Preta/M, 8 = Branca/M. */
    private UUID camisaBasica(int estoqueDoSeed) {
        return jdbc.queryForObject("""
                SELECT v.id FROM variante v
                JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' AND v.quantidade_estoque = ?
                """, UUID.class, estoqueDoSeed);
    }

    /** Carrinho ABERTO com 2 unidades de Preta/M e 1 de Branca/M. */
    private void carrinhoComTresCamisas(UUID empresa, UUID cliente) {
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        jdbc.update("INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, 2)",
                carrinho, camisaBasica(12));
        jdbc.update("INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, 1)",
                carrinho, camisaBasica(8));
    }

    @Test
    @DisplayName("T08 soma as quantidades, o total e os subtotais quando o cliente tem carrinho ABERTO na empresa")
    void deveDevolverCarrinhoComTotais_quandoClienteTemCarrinhoAberto() throws Exception {
        UUID cliente = cliente(lojaDemo());
        carrinhoComTresCamisas(lojaDemo(), cliente);

        mvc.perform(get("/api/carrinhos").param("clienteId", cliente.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clienteId").value(cliente.toString()))
                .andExpect(jsonPath("$.quantidadeItens").value(3))
                .andExpect(jsonPath("$.total").value(149.70))
                .andExpect(jsonPath("$.itens.length()").value(2))
                .andExpect(jsonPath("$.itens[?(@.quantidade == 2)].subtotal").value(99.80))
                .andExpect(jsonPath("$.itens[?(@.quantidade == 1)].subtotal").value(49.90))
                .andExpect(jsonPath("$.itens[0].varianteId").isNotEmpty())
                .andExpect(jsonPath("$.itens[0].nome").isNotEmpty())
                .andExpect(jsonPath("$.itens[0].precoUnitario").value(49.90));
    }

    @Test
    @DisplayName("T08 devolve 0 itens, total 0 e lista vazia quando o cliente não tem carrinho")
    void deveDevolverVazio_quandoClienteSemCarrinho() throws Exception {
        UUID cliente = cliente(lojaDemo());

        mvc.perform(get("/api/carrinhos").param("clienteId", cliente.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantidadeItens").value(0))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.itens.length()").value(0));
    }

    @Test
    @DisplayName("T08 devolve vazio, sem revelar o carrinho, quando o cliente é de outra empresa")
    void deveDevolverVazio_quandoClienteDeOutraEmpresa() throws Exception {
        UUID outra = outraEmpresa();
        UUID cliente = cliente(outra);
        carrinhoComTresCamisas(outra, cliente);

        mvc.perform(get("/api/carrinhos").param("clienteId", cliente.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantidadeItens").value(0))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.itens.length()").value(0));
    }

    @Test
    @DisplayName("T08 responde 400 com erro fixo, sem ecoar a entrada, quando clienteId é malformado")
    void deveResponder400ComErro_quandoClienteIdMalformado() throws Exception {
        mvc.perform(get("/api/carrinhos").param("clienteId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id de cliente inválido."));
    }
}
