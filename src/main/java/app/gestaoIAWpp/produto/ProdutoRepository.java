package app.gestaoIAWpp.produto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ProdutoRepository extends JpaRepository<Produto, UUID> {

    /**
     * Produtos ativos da empresa com opções, variantes, valores e a opção de cada valor carregados numa
     * única consulta (sem N+1). Variantes inativas vêm na coleção: o filtro fica no {@link ProdutoService}.
     */
    @Query("""
            select p from Produto p
            left join fetch p.opcoes
            left join fetch p.variantes v
            left join fetch v.valores vo
            left join fetch vo.opcao
            where p.empresaId = :empresaId and p.ativo = true
            """)
    List<Produto> catalogoAtivo(@Param("empresaId") UUID empresaId);

    /** Parte 1 do catálogo da gestão: opções e valores de todos os produtos da empresa (ativos e inativos). */
    @Query("""
            select distinct p from Produto p
            left join fetch p.opcoes o
            left join fetch o.valores
            where p.empresaId = :empresaId
            """)
    List<Produto> opcoesDaEmpresa(@Param("empresaId") UUID empresaId);

    /** Parte 2: variantes (ativas e inativas) com valores e opção de cada valor, dos mesmos produtos. */
    @Query("""
            select distinct p from Produto p
            left join fetch p.variantes v
            left join fetch v.valores vo
            left join fetch vo.opcao
            where p.empresaId = :empresaId
            """)
    List<Produto> variantesDaEmpresa(@Param("empresaId") UUID empresaId);

    /**
     * O catálogo da gestão: todos os produtos da empresa, ativos e inativos (RN12, D04), com opções, valores e
     * variantes carregados. São duas consultas porque juntar as duas coleções numa só multiplicaria as linhas (opções
     * x variantes); a segunda devolve as mesmas instâncias do contexto de persistência, já com a primeira coleção
     * carregada. Precisa rodar dentro de uma transação.
     */
    default List<Produto> catalogoDaEmpresa(UUID empresaId) {
        opcoesDaEmpresa(empresaId);
        return variantesDaEmpresa(empresaId);
    }

    @Query("""
            select p from Produto p
            left join fetch p.opcoes o
            left join fetch o.valores
            where p.empresaId = :empresaId and p.id = :id
            """)
    Optional<Produto> opcoesDoProduto(@Param("empresaId") UUID empresaId, @Param("id") UUID id);

    @Query("""
            select p from Produto p
            left join fetch p.variantes v
            left join fetch v.valores vo
            left join fetch vo.opcao
            where p.empresaId = :empresaId and p.id = :id
            """)
    Optional<Produto> variantesDoProduto(@Param("empresaId") UUID empresaId, @Param("id") UUID id);

    /** Um produto da empresa (ativo ou inativo), carregado como em {@link #catalogoDaEmpresa}. */
    default Optional<Produto> detalheDaEmpresa(UUID empresaId, UUID id) {
        opcoesDoProduto(empresaId, id);
        return variantesDoProduto(empresaId, id);
    }
}
