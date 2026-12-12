package app.gestaoIAWpp.pedido;

import java.util.UUID;
import org.springframework.data.repository.Repository;

/** O endereço só é lido e apagado pelo pedido, que já é filtrado pela empresa (RN16a). */
interface PedidoEnderecoRepository extends Repository<PedidoEndereco, UUID> {

    PedidoEndereco save(PedidoEndereco endereco);
}
