package app.gestaoIAWpp.pedido;

import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: leitura de pedido sempre filtra pela empresa (RN16a). */
interface PedidoRepository extends Repository<Pedido, UUID> {

    Pedido save(Pedido pedido);

    boolean existsByEmpresaIdAndClienteIdAndStatus(UUID empresaId, UUID clienteId, StatusPedido status);
}
