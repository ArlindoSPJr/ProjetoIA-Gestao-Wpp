package app.gestaoIAWpp.pedido;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Forma de entrega que uma empresa oferece (ex.: entrega própria, retirada na loja). */
@Entity
@Table(name = "forma_entrega")
class FormaEntrega {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(nullable = false)
    private String nome;

    @Column(nullable = false)
    private boolean ativo = true;

    @Column(name = "exige_endereco", nullable = false)
    private boolean exigeEndereco;

    protected FormaEntrega() {
    }

    UUID getId() {
        return id;
    }

    String getNome() {
        return nome;
    }

    boolean isExigeEndereco() {
        return exigeEndereco;
    }
}
