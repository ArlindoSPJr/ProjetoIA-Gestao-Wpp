package app.gestaoIAWpp.produto;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Categoria de produtos de uma empresa. Interna ao módulo: o resto do sistema vê {@link CategoriaResumo}. A gravação
 * é por SQL nativo condicional no {@link CategoriaRepository}; a entidade serve para ler. {@code nomeNormalizado}
 * (minúsculas, sem acento, espaços reduzidos) sustenta a unicidade do nome por empresa (D14).
 */
@Entity
@Table(name = "categoria")
class Categoria {

    @Id
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(nullable = false)
    private String nome;

    @Column(name = "nome_normalizado", nullable = false)
    private String nomeNormalizado;

    private String descricao;

    protected Categoria() {
    }

    Categoria(UUID id, UUID empresaId, String nome, String nomeNormalizado, String descricao) {
        this.id = id;
        this.empresaId = empresaId;
        this.nome = nome;
        this.nomeNormalizado = nomeNormalizado;
        this.descricao = descricao;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmpresaId() {
        return empresaId;
    }

    public String getNome() {
        return nome;
    }

    public String getNomeNormalizado() {
        return nomeNormalizado;
    }

    public String getDescricao() {
        return descricao;
    }
}
