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

@Entity
@Table(name = "mensagem_conversa")
class MensagemConversa {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "conversa_id", nullable = false)
    private UUID conversaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AutorMensagem autor;

    @Column(nullable = false)
    private String texto;

    @Column(name = "criado_em", insertable = false, updatable = false)
    private OffsetDateTime criadoEm;

    protected MensagemConversa() {
    }

    MensagemConversa(UUID conversaId, AutorMensagem autor, String texto) {
        this.conversaId = conversaId;
        this.autor = autor;
        this.texto = texto;
    }

    UUID getConversaId() {
        return conversaId;
    }

    AutorMensagem getAutor() {
        return autor;
    }

    String getTexto() {
        return texto;
    }

    OffsetDateTime getCriadoEm() {
        return criadoEm;
    }
}
