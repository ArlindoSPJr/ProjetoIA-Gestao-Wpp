package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import(TestcontainersConfiguration.class)
class PedidoSchemaIT {

    private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
    private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";

    /** Qual das quatro referências do pedido vem da outra empresa. */
    enum ReferenciaDeOutraEmpresa {
        CLIENTE, CARRINHO, FORMA_ENTREGA, FORMA_PAGAMENTO
    }

    /** Cliente, carrinho e formas de uma mesma empresa. */
    private record Referencias(UUID empresa, UUID cliente, UUID carrinho, UUID formaEntrega, UUID formaPagamento) {
    }

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
    }

    private UUID outraEmpresa() {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Outra Loja LTDA', 'Outra Loja', ?) RETURNING id
                """, UUID.class, DOCUMENTO_OUTRA_EMPRESA);
    }

    private Referencias referenciasDa(UUID empresa) {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        UUID formaEntrega = jdbc.queryForObject("""
                INSERT INTO forma_entrega (empresa_id, nome, exige_endereco)
                VALUES (?, ?, true) RETURNING id
                """, UUID.class, empresa, "entrega-" + UUID.randomUUID());
        UUID formaPagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "pagamento-" + UUID.randomUUID());
        return new Referencias(empresa, cliente, carrinho, formaEntrega, formaPagamento);
    }

    /** Número nulo = o próximo da empresa (maior + 1). */
    private UUID inserirPedido(UUID empresa, UUID cliente, UUID carrinho, UUID formaEntrega, UUID formaPagamento,
            String status, Integer numero) {
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, ?, coalesce(?, (SELECT coalesce(max(numero), 0) + 1 FROM pedido WHERE empresa_id = ?)))
                RETURNING id
                """, UUID.class, empresa, cliente, carrinho, formaEntrega, formaPagamento, status, numero, empresa);
    }

    private UUID inserirPedido(UUID empresa, UUID cliente, UUID carrinho, UUID formaEntrega, UUID formaPagamento,
            String status) {
        return inserirPedido(empresa, cliente, carrinho, formaEntrega, formaPagamento, status, null);
    }

    private UUID inserirPedido(Referencias r) {
        return inserirPedido(r.empresa(), r.cliente(), r.carrinho(), r.formaEntrega(), r.formaPagamento(),
                "AGUARDANDO_VALIDACAO");
    }

    private UUID inserirPedidoComNumero(Referencias r, int numero) {
        return inserirPedido(r.empresa(), r.cliente(), r.carrinho(), r.formaEntrega(), r.formaPagamento(),
                "AGUARDANDO_VALIDACAO", numero);
    }

    private void inserirEndereco(UUID pedido, String cep, String uf) {
        jdbc.update("""
                INSERT INTO pedido_endereco (pedido_id, cep, logradouro, numero, bairro, cidade, uf)
                VALUES (?, ?, 'Rua A', '10', 'Centro', 'São Paulo', ?)
                """, pedido, cep, uf);
    }

    @Test
    @DisplayName("T19 seed da Loja Demo tem as formas da RN14")
    void deveTerAsFormasDaRn14_quandoMigrationsAplicadas() {
        UUID empresa = lojaDemo();

        List<Map<String, Object>> entregas = jdbc.queryForList(
                "SELECT nome, ativo, exige_endereco FROM forma_entrega WHERE empresa_id = ? ORDER BY nome", empresa);
        List<Map<String, Object>> pagamentos = jdbc.queryForList(
                "SELECT nome, ativo FROM forma_pagamento WHERE empresa_id = ? ORDER BY nome", empresa);

        assertThat(entregas).hasSize(2);
        assertThat(entregas).extracting(l -> l.get("nome"), l -> l.get("exige_endereco"))
                .containsExactlyInAnyOrder(
                        tuple("Entrega própria", true),
                        tuple("Retirada na loja", false));
        assertThat(entregas).extracting(l -> l.get("ativo")).containsOnly(true);
        assertThat(pagamentos).hasSize(3);
        assertThat(pagamentos).extracting(l -> l.get("nome"))
                .containsExactlyInAnyOrder("Pix", "Cartão de crédito (link)", "Dinheiro");
        assertThat(pagamentos).extracting(l -> l.get("ativo")).containsOnly(true);
    }

    @Test
    @DisplayName("deve aceitar pedido com todas as referências da mesma empresa")
    void deveAceitarPedido_quandoTodasAsReferenciasSaoDaMesmaEmpresa() {
        Referencias a = referenciasDa(lojaDemo());

        assertThatCode(() -> inserirPedido(a)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "T50 pedido recusa {0} de outra empresa")
    @EnumSource(ReferenciaDeOutraEmpresa.class)
    void deveRecusarPedido_quandoUmaReferenciaEDeOutraEmpresa(ReferenciaDeOutraEmpresa intrusa) {
        Referencias a = referenciasDa(lojaDemo());
        Referencias b = referenciasDa(outraEmpresa());

        UUID cliente = intrusa == ReferenciaDeOutraEmpresa.CLIENTE ? b.cliente() : a.cliente();
        UUID carrinho = intrusa == ReferenciaDeOutraEmpresa.CARRINHO ? b.carrinho() : a.carrinho();
        UUID formaEntrega = intrusa == ReferenciaDeOutraEmpresa.FORMA_ENTREGA ? b.formaEntrega() : a.formaEntrega();
        UUID formaPagamento = intrusa == ReferenciaDeOutraEmpresa.FORMA_PAGAMENTO ? b.formaPagamento()
                : a.formaPagamento();

        assertThatThrownBy(() -> inserirPedido(a.empresa(), cliente, carrinho, formaEntrega, formaPagamento,
                "AGUARDANDO_VALIDACAO")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("deve recusar status fora da lista")
    void deveRecusarPedido_quandoStatusForaDaLista() {
        Referencias a = referenciasDa(lojaDemo());

        assertThatThrownBy(() -> inserirPedido(a.empresa(), a.cliente(), a.carrinho(), a.formaEntrega(),
                a.formaPagamento(), "XPTO")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("T23 o banco recusa dois pedidos com o mesmo número na mesma empresa")
    void deveRecusarPedido_quandoNumeroRepetidoNaMesmaEmpresa() {
        UUID empresa = lojaDemo();
        inserirPedidoComNumero(referenciasDa(empresa), 1);
        Referencias segundo = referenciasDa(empresa);

        assertThatThrownBy(() -> inserirPedidoComNumero(segundo, 1))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("T23 o mesmo número em empresas diferentes não colide")
    void deveAceitarPedidos_quandoMesmoNumeroEmEmpresasDiferentes() {
        Referencias a = referenciasDa(lojaDemo());
        Referencias b = referenciasDa(outraEmpresa());

        assertThatCode(() -> {
            inserirPedidoComNumero(a, 1);
            inserirPedidoComNumero(b, 1);
        }).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "deve recusar endereço com cep={0} e uf={1}")
    @CsvSource({"1234567, SP", "12345678, XX"})
    void deveRecusarEndereco_quandoCepOuUfInvalidos(String cep, String uf) {
        UUID pedido = inserirPedido(referenciasDa(lojaDemo()));

        assertThatThrownBy(() -> inserirEndereco(pedido, cep, uf)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
