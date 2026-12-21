package app.gestaoIAWpp.produto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Estende {@link Repository} (sem {@code findById}): toda leitura e escrita filtra por {@code empresaId} (RN19).
 * As escritas são SQL nativo condicional: o resultado diz se a categoria existia (e era da empresa), sem ler antes.
 * Limpam o contexto de persistência ({@code clearAutomatically}): leia de novo o que precisar depois delas.
 */
interface CategoriaRepository extends Repository<Categoria, UUID> {

    List<Categoria> findByEmpresaId(UUID empresaId);

    Optional<Categoria> findByEmpresaIdAndNomeNormalizado(UUID empresaId, String nomeNormalizado);

    /** As categorias da empresa com a quantidade de produtos (ativos e inativos) de cada uma, sem ordem. */
    @Query("""
            select new app.gestaoIAWpp.produto.CategoriaResumo(c.id, c.nome, c.descricao, count(p))
            from Categoria c left join Produto p on p.empresaId = c.empresaId and p.categoriaId = c.id
            where c.empresaId = :empresaId
            group by c.id, c.nome, c.descricao
            """)
    List<CategoriaResumo> resumos(@Param("empresaId") UUID empresaId);

    /**
     * O nome da categoria da empresa, lido com {@code FOR KEY SHARE}: um {@code DELETE} concorrente espera o commit de
     * quem salva um produto com ela (e o {@code SET NULL} deixa o produto sem categoria); se o {@code DELETE} chegou
     * antes, a linha não existe mais e o resultado vem vazio.
     */
    @Query(nativeQuery = true, value = "SELECT nome FROM categoria WHERE empresa_id = :empresaId AND id = :id FOR KEY SHARE")
    Optional<String> nomeTravandoParaProduto(@Param("empresaId") UUID empresaId, @Param("id") UUID id);

    @Query("select count(p) from Produto p where p.empresaId = :empresaId and p.categoriaId = :categoriaId")
    long contarProdutos(@Param("empresaId") UUID empresaId, @Param("categoriaId") UUID categoriaId);

    /** 0 linhas quando o nome normalizado já existe na empresa (D14): a corrida entre duas criações cai aqui, sem erro. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO categoria (id, empresa_id, nome, nome_normalizado, descricao)
            VALUES (:id, :empresaId, :nome, :nomeNormalizado, :descricao)
            ON CONFLICT (empresa_id, nome_normalizado) DO NOTHING
            """)
    int inserir(@Param("id") UUID id, @Param("empresaId") UUID empresaId, @Param("nome") String nome,
            @Param("nomeNormalizado") String nomeNormalizado, @Param("descricao") String descricao);

    /** 0 linhas quando a categoria não existe na empresa. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE categoria
            SET nome = :nome, nome_normalizado = :nomeNormalizado, descricao = :descricao, atualizado_em = now()
            WHERE empresa_id = :empresaId AND id = :id
            """)
    int atualizar(@Param("id") UUID id, @Param("empresaId") UUID empresaId, @Param("nome") String nome,
            @Param("nomeNormalizado") String nomeNormalizado, @Param("descricao") String descricao);

    /** Os produtos da categoria ficam sem categoria pela chave estrangeira ({@code ON DELETE SET NULL}). 0 linhas se não existe. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM categoria WHERE empresa_id = :empresaId AND id = :id")
    int apagar(@Param("empresaId") UUID empresaId, @Param("id") UUID id);
}
