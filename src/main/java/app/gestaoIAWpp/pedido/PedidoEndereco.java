package app.gestaoIAWpp.pedido;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Endereço de entrega de um pedido (um por pedido); só existe quando a forma de entrega exige endereço. */
@Entity
@Table(name = "pedido_endereco")
class PedidoEndereco {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "pedido_id", nullable = false)
    private UUID pedidoId;

    @Column(nullable = false)
    private String cep;

    @Column(nullable = false)
    private String logradouro;

    @Column(nullable = false)
    private String numero;

    private String complemento;

    @Column(nullable = false)
    private String bairro;

    @Column(nullable = false)
    private String cidade;

    @Column(nullable = false)
    private String uf;

    protected PedidoEndereco() {
    }

    PedidoEndereco(UUID pedidoId, Endereco endereco) {
        this.pedidoId = pedidoId;
        this.cep = endereco.cep();
        this.logradouro = endereco.logradouro();
        this.numero = endereco.numero();
        this.complemento = endereco.complemento();
        this.bairro = endereco.bairro();
        this.cidade = endereco.cidade();
        this.uf = endereco.uf();
    }

    UUID getPedidoId() {
        return pedidoId;
    }

    Endereco toEndereco() {
        return new Endereco(cep, logradouro, numero, complemento, bairro, cidade, uf);
    }
}
