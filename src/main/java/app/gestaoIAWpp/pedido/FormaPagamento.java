package app.gestaoIAWpp.pedido;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Forma de pagamento que uma empresa aceita (só a preferência do cliente: o bot não coleta dados de cartão). */
@Entity
@Table(name = "forma_pagamento")
class FormaPagamento {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(nullable = false)
    private String nome;

    @Column(nullable = false)
    private boolean ativo = true;

    protected FormaPagamento() {
    }

    /** Para fixtures de teste; as formas reais nascem por migration (seed). A forma nasce ativa. */
    FormaPagamento(UUID id, UUID empresaId, String nome) {
        this.id = id;
        this.empresaId = empresaId;
        this.nome = nome;
    }

    UUID getId() {
        return id;
    }

    UUID getEmpresaId() {
        return empresaId;
    }

    String getNome() {
        return nome;
    }

    boolean isAtivo() {
        return ativo;
    }
}
