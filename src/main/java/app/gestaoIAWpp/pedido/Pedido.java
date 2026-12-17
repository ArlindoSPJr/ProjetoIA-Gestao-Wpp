package app.gestaoIAWpp.pedido;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Pedido de um cliente numa empresa. Guarda só os ids de cliente, carrinho e formas: o banco garante,
 * por chave estrangeira composta, que todos são da mesma empresa do pedido (RN16e).
 */
@Entity
@Table(name = "pedido")
class Pedido {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "cliente_id", nullable = false)
    private UUID clienteId;

    @Column(name = "carrinho_id", nullable = false)
    private UUID carrinhoId;

    @Column(name = "forma_entrega_id", nullable = false)
    private UUID formaEntregaId;

    @Column(name = "forma_pagamento_id", nullable = false)
    private UUID formaPagamentoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusPedido status;

    /** Número sequencial por empresa (RN11): é o que o cliente e o atendente leem, no lugar do id. */
    @Column(nullable = false)
    private int numero;

    @Column(name = "criado_em", insertable = false, updatable = false)
    private OffsetDateTime criadoEm;

    /** Frete e total gravados na validação (D02); nulos até lá. Só o {@code UPDATE} da validação os escreve. */
    @Column(insertable = false, updatable = false)
    private BigDecimal frete;

    @Column(name = "valor_total", insertable = false, updatable = false)
    private BigDecimal valorTotal;

    protected Pedido() {
    }

    /** O pedido nasce aguardando a validação do atendente. */
    Pedido(UUID empresaId, UUID clienteId, UUID carrinhoId, UUID formaEntregaId, UUID formaPagamentoId, int numero) {
        this.empresaId = empresaId;
        this.clienteId = clienteId;
        this.carrinhoId = carrinhoId;
        this.formaEntregaId = formaEntregaId;
        this.formaPagamentoId = formaPagamentoId;
        this.status = StatusPedido.AGUARDANDO_VALIDACAO;
        this.numero = numero;
    }

    UUID getId() {
        return id;
    }

    StatusPedido getStatus() {
        return status;
    }

    UUID getClienteId() {
        return clienteId;
    }

    UUID getCarrinhoId() {
        return carrinhoId;
    }

    OffsetDateTime getCriadoEm() {
        return criadoEm;
    }

    BigDecimal getFrete() {
        return frete;
    }

    BigDecimal getValorTotal() {
        return valorTotal;
    }

    UUID getFormaEntregaId() {
        return formaEntregaId;
    }

    UUID getFormaPagamentoId() {
        return formaPagamentoId;
    }

    int getNumero() {
        return numero;
    }

}
