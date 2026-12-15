package app.gestaoIAWpp.pedido;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: leitura de pedido sempre filtra pela empresa (RN16a). */
interface PedidoRepository extends Repository<Pedido, UUID> {

    Pedido save(Pedido pedido);

    /** Só os pedidos da empresa entre os ids recebidos (RN16a), do menor número para o maior. */
    List<Pedido> findByEmpresaIdAndIdInOrderByNumeroAsc(UUID empresaId, Collection<UUID> ids);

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
