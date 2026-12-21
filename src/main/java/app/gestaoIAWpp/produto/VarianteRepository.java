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

interface VarianteRepository extends JpaRepository<Variante, UUID> {

    /** Variante ativa, de produto ativo da empresa, com produto, valores e opções carregados (RN06, RN07). */
    @Query("""
            select v from Variante v
            join fetch v.produto p
            left join fetch v.valores vo
            left join fetch vo.opcao
            where v.id = :varianteId and p.empresaId = :empresaId and v.ativo = true and p.ativo = true
            """)
    Optional<Variante> daEmpresa(@Param("varianteId") UUID varianteId, @Param("empresaId") UUID empresaId);

    /**
     * RN01: baixa atômica. Um único UPDATE condicionado ao saldo; 0 linhas afetadas = estoque insuficiente.
     * Limpa o contexto de persistência para leituras seguintes não verem o estoque antigo.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE variante SET quantidade_estoque = quantidade_estoque - :quantidade, atualizado_em = now()
            WHERE id = :varianteId AND quantidade_estoque >= :quantidade
            """)
    int baixarEstoque(@Param("varianteId") UUID varianteId, @Param("quantidade") int quantidade);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE variante SET quantidade_estoque = quantidade_estoque + :quantidade, atualizado_em = now()
            WHERE id = :varianteId
            """)
    int devolverEstoque(@Param("varianteId") UUID varianteId, @Param("quantidade") int quantidade);

    /**
     * RN09, RN11: grava o estoque que o atendente digitou só se ele ainda é o que ele viu (D06). 0 linhas afetadas =
     * o estoque mudou no meio. Limpa o contexto de persistência para leituras seguintes não verem o estoque antigo.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE variante SET quantidade_estoque = :estoqueNovo, atualizado_em = now()
            WHERE id = :varianteId AND quantidade_estoque = :estoqueAnterior
            """)
    int ajustarEstoque(@Param("varianteId") UUID varianteId, @Param("estoqueAnterior") int estoqueAnterior,
            @Param("estoqueNovo") int estoqueNovo);

    /** O estoque que está no banco agora (consulta escalar: não devolve o valor guardado no contexto de persistência). */
    @Query("select v.quantidadeEstoque from Variante v where v.id = :varianteId")
    Optional<Integer> estoqueAtual(@Param("varianteId") UUID varianteId);

    /**
     * Resumo em lote para o carrinho: as variantes pelos ids, com produto, valores e opções carregados. Sem filtro
     * de ativo (RN08): o resumo de um carrinho aberto mostra o preço atual mesmo de variante desativada depois.
     */
    @Query("""
            select distinct v from Variante v
            join fetch v.produto
            left join fetch v.valores vo
            left join fetch vo.opcao
            where v.id in :ids
            """)
    List<Variante> resumoDasVariantes(@Param("ids") Collection<UUID> ids);

    /**
     * RN06: as variantes da empresa que têm SKU (de qualquer produto, ativo ou não), com o produto e os valores
     * carregados para dar nome a quem usa o SKU. A comparação normalizada do SKU é feita em Java.
     */
    @Query("""
            select distinct v from Variante v
            join fetch v.produto p
            left join fetch v.valores vo
            left join fetch vo.opcao
            where p.empresaId = :empresaId and v.sku is not null
            """)
    List<Variante> comSkuDaEmpresa(@Param("empresaId") UUID empresaId);

    /**
     * D09: dos ids dados, os das variantes que já estiveram em algum carrinho, de qualquer status. É a regra que a chave
     * estrangeira de {@code item_carrinho} já impõe, só que lida antes para dizer qual variante é; o {@code produto} não
     * pode depender do {@code carrinho} (ciclo), então a leitura é nativa e só leitura.
     */
    @Query(nativeQuery = true, value = "SELECT DISTINCT variante_id FROM item_carrinho WHERE variante_id IN (:ids)")
    List<UUID> idsJaEmCarrinho(@Param("ids") Collection<UUID> ids);

    /**
     * D09: trava as linhas das variantes (em ordem de id, para não haver impasse entre dois PUT). Quem adiciona a
     * variante a um carrinho cria um item que referencia a linha e conflita com este lock: ou o item já está
     * commitado quando {@link #idsJaEmCarrinho} lê, ou espera o fim do PUT. Sem o lock, o {@code DELETE} bateria na
     * chave estrangeira com 500 em vez do 409.
     */
    @Query(nativeQuery = true, value = "SELECT id FROM variante WHERE id IN (:ids) ORDER BY id FOR UPDATE")
    List<UUID> travar(@Param("ids") Collection<UUID> ids);

    /** RN08: apaga as variantes (as ligações com os valores saem pelo {@code ON DELETE CASCADE}). Limpa o contexto. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM variante WHERE id IN (:ids)")
    int excluir(@Param("ids") Collection<UUID> ids);
}
