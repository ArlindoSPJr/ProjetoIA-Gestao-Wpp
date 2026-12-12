package app.gestaoIAWpp.pedido;

import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: leitura de pedido sempre filtra pela empresa (RN16a). */
interface PedidoRepository extends Repository<Pedido, UUID> {

    Pedido save(Pedido pedido);

    boolean existsByEmpresaIdAndClienteIdAndStatus(UUID empresaId, UUID clienteId, StatusPedido status);

    /** Os endereços saem pelo {@code ON DELETE CASCADE} da V6: é um DELETE em massa, sem passar pelo Hibernate. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Pedido p where p.empresaId = :empresaId")
    int apagarDaEmpresa(@Param("empresaId") UUID empresaId);
}
