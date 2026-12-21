package app.gestaoIAWpp.produto;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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

    /** O produto existe na empresa (ativo ou não); a edição checa antes de validar o formulário (404 antes de 400). */
    boolean existsByIdAndEmpresaId(UUID id, UUID empresaId);

    /**
     * RN10: soma 1 à versão só se ela ainda é a que o atendente viu; 0 linhas = outra pessoa salvou antes (409). Tranca a
     * linha do produto até o commit, então duas edições do mesmo produto se enfileiram aqui. Limpa o contexto de
     * persistência: o produto lido depois já traz a versão nova.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE produto SET versao = versao + 1, atualizado_em = now()
            WHERE id = :id AND empresa_id = :empresaId AND versao = :versao
            """)
    int incrementarVersao(@Param("empresaId") UUID empresaId, @Param("id") UUID id, @Param("versao") int versao);

    /**
     * RN07, RN08: apaga os valores e, antes, a ligação deles com as variantes que continuam (a chave estrangeira da
     * ligação é {@code RESTRICT}). Os valores de uma opção excluída entram aqui antes da opção.
     */
    default void excluirValores(Collection<UUID> ids) {
        desligarValores(ids);
        apagarValores(ids);
    }

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM variante_valor WHERE valor_opcao_id IN (:ids)")
    int desligarValores(@Param("ids") Collection<UUID> ids);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM valor_opcao WHERE id IN (:ids)")
    int apagarValores(@Param("ids") Collection<UUID> ids);

    /** RN07: apaga as opções, que já não têm valores (rodar depois de {@link #excluirValores}). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM opcao WHERE id IN (:ids)")
    int excluirOpcoes(@Param("ids") Collection<UUID> ids);
}
