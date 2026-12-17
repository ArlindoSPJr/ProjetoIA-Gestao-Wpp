package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import(TestcontainersConfiguration.class)
class PedidoRepositoryIT {

    @Autowired
    PedidoRepository pedidos;

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID novoCliente(UUID empresa) {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    private UUID novoCarrinho(UUID empresa, UUID cliente) {
        return jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
    }

    private UUID formaEntrega(UUID empresa) {
        return jdbc.queryForObject("SELECT id FROM forma_entrega WHERE empresa_id = ? AND nome = 'Retirada na loja'",
                UUID.class, empresa);
    }

    private UUID formaPagamento(UUID empresa) {
        return jdbc.queryForObject("SELECT id FROM forma_pagamento WHERE empresa_id = ? AND nome = 'Pix'",
                UUID.class, empresa);
    }

    /** Pedido AGUARDANDO_VALIDACAO do cliente, com o carrinho dado e as formas da Loja Demo. */
    private Pedido pedidoDe(UUID empresa, UUID cliente, UUID carrinho) {
        return new Pedido(empresa, cliente, carrinho, formaEntrega(empresa), formaPagamento(empresa),
                pedidos.proximoNumero(empresa));
    }

    @Test
    @DisplayName("T47 dois pedidos AGUARDANDO_VALIDACAO do mesmo cliente violam o índice único")
    void deveFalhar_quandoClienteTemDoisPedidosAguardandoValidacao() {
        UUID empresa = lojaDemo();
        UUID cliente = novoCliente(empresa);
        UUID carrinho = novoCarrinho(empresa, cliente);
        pedidos.save(pedidoDe(empresa, cliente, carrinho));
        em.flush();
        pedidos.save(pedidoDe(empresa, cliente, carrinho));

        // O flush direto no EntityManager não passa pela tradução de exceções do Spring Data: chega a do Hibernate.
        assertThatThrownBy(em::flush)
                .isInstanceOf(PersistenceException.class)
                .hasMessageContaining("ux_pedido_aguardando_por_cliente");
    }

    @Test
    @DisplayName("T47 pedidos AGUARDANDO_VALIDACAO de clientes diferentes coexistem")
    void devePermitir_quandoClientesDiferentesTemPedidoAguardandoValidacao() {
        UUID empresa = lojaDemo();
        UUID primeiro = novoCliente(empresa);
        UUID segundo = novoCliente(empresa);
        pedidos.save(pedidoDe(empresa, primeiro, novoCarrinho(empresa, primeiro)));
        pedidos.save(pedidoDe(empresa, segundo, novoCarrinho(empresa, segundo)));
        UUID semPedido = novoCliente(empresa);
        em.flush();

        assertThat(pedidos.existsByEmpresaIdAndClienteIdAndStatus(empresa, primeiro, StatusPedido.AGUARDANDO_VALIDACAO))
                .isTrue();
        assertThat(pedidos.existsByEmpresaIdAndClienteIdAndStatus(empresa, segundo, StatusPedido.AGUARDANDO_VALIDACAO))
                .isTrue();
        assertThat(pedidos.existsByEmpresaIdAndClienteIdAndStatus(empresa, semPedido, StatusPedido.AGUARDANDO_VALIDACAO))
                .isFalse();
    }

    @Test
    @DisplayName("validar só afeta o pedido da empresa que aguarda validação: outra empresa e outro status dão 0 linhas")
    void deveAfetarUmaLinhaSoParaPedidoDaEmpresaAguardandoValidacao() {
        UUID empresa = lojaDemo();
        UUID cliente = novoCliente(empresa);
        Pedido salvo = pedidos.save(pedidoDe(empresa, cliente, novoCarrinho(empresa, cliente)));
        em.flush();
        UUID id = salvo.getId();
        UUID outraEmpresa = UUID.randomUUID();

        assertThat(pedidos.validar(outraEmpresa, id, new BigDecimal("15.00"), new BigDecimal("115.00"))).isZero();
        assertThat(pedidos.validar(empresa, id, new BigDecimal("15.00"), new BigDecimal("115.00"))).isEqualTo(1);
        assertThat(pedidos.validar(empresa, id, new BigDecimal("20.00"), new BigDecimal("120.00"))).isZero();

        Pedido relido = pedidos.findByIdAndEmpresaId(id, empresa).orElseThrow();
        assertThat(relido.getStatus()).isEqualTo(StatusPedido.AGUARDANDO_PAGAMENTO);
        assertThat(relido.getFrete()).isEqualByComparingTo("15.00");
        assertThat(relido.getValorTotal()).isEqualByComparingTo("115.00");
    }
}
