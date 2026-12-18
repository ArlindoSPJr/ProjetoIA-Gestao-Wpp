package app.gestaoIAWpp.pedido;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: leitura de pedido sempre filtra pela empresa (RN16a). */
interface PedidoRepository extends Repository<Pedido, UUID> {

    Pedido save(Pedido pedido);

    /** O pedido só vem se é da empresa (RN12, RN16a): id de outra empresa é "não encontrado". */
    Optional<Pedido> findByIdAndEmpresaId(UUID id, UUID empresaId);

    /**
     * RN01: a página da lista da empresa, do {@code criado_em} mais recente para o mais antigo (empate: maior
     * {@code numero}). {@code status} nulo traz todos. O {@code Pageable} só pagina: a ordem é a da consulta.
     */
    @Query("""
            select p from Pedido p
            where p.empresaId = :empresaId and (:status is null or p.status = :status)
            order by p.criadoEm desc, p.numero desc
            """)
    List<Pedido> pagina(@Param("empresaId") UUID empresaId, @Param("status") StatusPedido status, Pageable pageable);

    /** O total do mesmo filtro da {@link #pagina}, para o rodapé "1–10 de N". */
    @Query("""
            select count(p) from Pedido p
            where p.empresaId = :empresaId and (:status is null or p.status = :status)
            """)
    long contar(@Param("empresaId") UUID empresaId, @Param("status") StatusPedido status);

    /**
     * RN04: valida o pedido. O UPDATE é condicional ao status {@code AGUARDANDO_VALIDACAO} e à empresa, então de dois
     * atendentes simultâneos só um afeta a linha (D01). Devolve 1 se validou ou 0 se o pedido já não aguarda
     * validação. {@code frete} nulo (retirada) grava NULL, por isso o {@code CAST}: o PostgreSQL não infere o tipo de
     * um parâmetro nulo. É {@code @Modifying} com {@code clearAutomatically}, e não {@code RETURNING}, para o
     * {@code findByIdAndEmpresaId} seguinte reler o pedido do banco em vez de devolver o do contexto, com o status velho.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE pedido SET status = 'AGUARDANDO_PAGAMENTO', frete = CAST(:frete AS numeric), valor_total = :total
            WHERE id = :id AND empresa_id = :empresaId AND status = 'AGUARDANDO_VALIDACAO'
            """)
    int validar(@Param("empresaId") UUID empresaId, @Param("id") UUID id, @Param("frete") BigDecimal frete,
            @Param("total") BigDecimal total);

    /**
     * RN06: cancela o pedido. O UPDATE é condicional ao status {@code AGUARDANDO_VALIDACAO} e à empresa, então de dois
     * cancelamentos simultâneos só um afeta a linha (D01) e o estoque volta uma vez só. Devolve o carrinho (para
     * abandoná-lo) e o cliente (para o evento) do pedido cancelado, ou vazio se ele não aguarda validação, não existe
     * ou é de outra empresa. É {@code RETURNING}, sem {@code @Modifying}: o serviço não lê o pedido antes, então não há
     * entidade velha no contexto de persistência e a releitura do detalhe vê o status novo.
     */
    @Query(nativeQuery = true, value = """
            UPDATE pedido SET status = 'CANCELADO'
            WHERE id = :id AND empresa_id = :empresaId AND status = 'AGUARDANDO_VALIDACAO'
            RETURNING carrinho_id AS carrinhoId, cliente_id AS clienteId
            """)
    Optional<DoCancelamento> cancelar(@Param("empresaId") UUID empresaId, @Param("id") UUID id);

    /** RN07: conclui o pedido (mesmo padrão do {@link #cancelar}, de {@code AGUARDANDO_PAGAMENTO}); devolve o cliente. */
    @Query(nativeQuery = true, value = """
            UPDATE pedido SET status = 'CONCLUIDO'
            WHERE id = :id AND empresa_id = :empresaId AND status = 'AGUARDANDO_PAGAMENTO'
            RETURNING cliente_id
            """)
    Optional<UUID> concluir(@Param("empresaId") UUID empresaId, @Param("id") UUID id);

    /** RN08: separa 404 (não existe na empresa) de 409 quando o UPDATE condicional não afeta linha. */
    boolean existsByIdAndEmpresaId(UUID id, UUID empresaId);

    /** O que o {@link #cancelar} devolve: os ids do carrinho a abandonar e do cliente do evento. */
    interface DoCancelamento {
        UUID getCarrinhoId();

        UUID getClienteId();
    }

    boolean existsByEmpresaIdAndClienteIdAndStatus(UUID empresaId, UUID clienteId, StatusPedido status);

    /**
     * RN11: o próximo número da empresa. O upsert é atômico: o lock da linha do contador serializa os
     * {@code finalizar} concorrentes da empresa, e a primeira chamada de uma empresa cria a linha com 1. Sem
     * {@code @Modifying}: devolve o valor. O contador nunca volta atrás, nem quando os pedidos são apagados.
     */
    @Query(value = """
            INSERT INTO pedido_contador (empresa_id, ultimo_numero) VALUES (:empresaId, 1)
            ON CONFLICT (empresa_id) DO UPDATE SET ultimo_numero = pedido_contador.ultimo_numero + 1
            RETURNING ultimo_numero
            """, nativeQuery = true)
    int proximoNumero(@Param("empresaId") UUID empresaId);

    /** Os endereços saem pelo {@code ON DELETE CASCADE} da V6: é um DELETE em massa, sem passar pelo Hibernate. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Pedido p where p.empresaId = :empresaId")
    int apagarDaEmpresa(@Param("empresaId") UUID empresaId);
}
