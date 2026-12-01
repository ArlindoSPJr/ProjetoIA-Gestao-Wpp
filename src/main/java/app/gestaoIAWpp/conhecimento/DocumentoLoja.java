package app.gestaoIAWpp.conhecimento;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Um documento da base de conhecimento de uma loja: o texto original, de onde veio e quando foi cadastrado. */
@Entity
@Table(name = "documento_loja")
class DocumentoLoja {

    @Id
    @GeneratedValue
    private UUID id;

    private UUID empresaId;

    private String titulo;

    @Enumerated(EnumType.STRING)
    private OrigemDocumento origem;

    private String conteudo;

    private Instant criadoEm;

    protected DocumentoLoja() {
    }

    DocumentoLoja(UUID empresaId, String titulo, OrigemDocumento origem, String conteudo) {
        this.empresaId = empresaId;
        this.titulo = titulo;
        this.origem = origem;
        this.conteudo = conteudo;
        this.criadoEm = Instant.now();
    }

    UUID getId() {
        return id;
    }

    UUID getEmpresaId() {
        return empresaId;
    }

    String getTitulo() {
        return titulo;
    }

    OrigemDocumento getOrigem() {
        return origem;
    }

    String getConteudo() {
        return conteudo;
    }

    Instant getCriadoEm() {
        return criadoEm;
    }
}
