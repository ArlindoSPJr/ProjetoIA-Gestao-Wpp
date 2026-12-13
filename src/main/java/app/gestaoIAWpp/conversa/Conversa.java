package app.gestaoIAWpp.conversa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Conversa de um cliente numa empresa: no máximo uma não encerrada por cliente (índice parcial da V8). */
@Entity
@Table(name = "conversa")
class Conversa {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "cliente_id", nullable = false)
    private UUID clienteId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoConversa estado;

    @Column(name = "ultima_mensagem_cliente_em")
    private OffsetDateTime ultimaMensagemClienteEm;

    protected Conversa() {
    }

    /** A conversa nasce atendida pelo bot. */
    Conversa(UUID empresaId, UUID clienteId) {
        this.empresaId = empresaId;
        this.clienteId = clienteId;
        this.estado = EstadoConversa.BOT;
    }

    UUID getId() {
        return id;
    }

    UUID getEmpresaId() {
        return empresaId;
    }

    UUID getClienteId() {
        return clienteId;
    }

    EstadoConversa getEstado() {
        return estado;
    }

    OffsetDateTime getUltimaMensagemClienteEm() {
        return ultimaMensagemClienteEm;
    }

    void registrarMensagemDoCliente(OffsetDateTime agora) {
        this.ultimaMensagemClienteEm = agora;
    }

    void aguardarHumano() {
        this.estado = EstadoConversa.AGUARDANDO_HUMANO;
    }
}
