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

    /** Para fixtures de teste; as formas reais nascem por migration (seed). A forma nasce ativa. */
    FormaEntrega(UUID id, UUID empresaId, String nome, boolean exigeEndereco) {
        this.id = id;
        this.empresaId = empresaId;
        this.nome = nome;
        this.exigeEndereco = exigeEndereco;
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

    boolean isExigeEndereco() {
        return exigeEndereco;
    }
}
