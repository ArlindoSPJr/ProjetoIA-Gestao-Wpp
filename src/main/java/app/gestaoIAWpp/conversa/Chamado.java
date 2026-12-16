package app.gestaoIAWpp.conversa;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Chamado ao atendente: no máximo um aberto por conversa; os motivos acumulam em ordem (RN07). */
@Entity
@Table(name = "chamado")
class Chamado {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "conversa_id", nullable = false)
    private UUID conversaId;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "pedido_id")
    private UUID pedidoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusChamado status;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "chamado_motivo", joinColumns = @JoinColumn(name = "chamado_id"))
    @OrderColumn(name = "ordem")
    @Column(name = "motivo")
    @Enumerated(EnumType.STRING)
    private List<MotivoChamado> motivos = new ArrayList<>();

    @Column(name = "criado_em", insertable = false, updatable = false)
    private OffsetDateTime criadoEm;

    protected Chamado() {
    }

    /** O chamado nasce aberto, com o primeiro motivo. */
    Chamado(UUID conversaId, UUID empresaId, UUID pedidoId, MotivoChamado motivo) {
        this.conversaId = conversaId;
        this.empresaId = empresaId;
        this.pedidoId = pedidoId;
        this.status = StatusChamado.ABERTO;
        this.motivos.add(motivo);
    }

    /** Acrescenta o motivo; o pedido só é trocado se o recebido não for nulo. */
    void acrescentar(MotivoChamado motivo, UUID pedidoId) {
        motivos.add(motivo);
        if (pedidoId != null) {
            this.pedidoId = pedidoId;
        }
    }

    /** O atendente assumiu a conversa: o chamado deixa de estar aberto. */
    void atender() {
        this.status = StatusChamado.ATENDIDO;
    }

    UUID getId() {
        return id;
    }

    UUID getConversaId() {
        return conversaId;
    }

    UUID getPedidoId() {
        return pedidoId;
    }

    StatusChamado getStatus() {
        return status;
    }

    List<MotivoChamado> getMotivos() {
        return motivos;
    }

    OffsetDateTime getCriadoEm() {
        return criadoEm;
    }
}
