package app.gestaoIAWpp.pedido;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: forma de outra empresa é "não encontrada" (RN16d). */
interface FormaPagamentoRepository extends Repository<FormaPagamento, UUID> {

    Optional<FormaPagamento> findByIdAndEmpresaIdAndAtivoTrue(UUID id, UUID empresaId);

    /** Inclui as inativas: o pedido antigo continua mostrando a forma que escolheu. */
    List<FormaPagamento> findByEmpresaIdAndIdIn(UUID empresaId, Collection<UUID> ids);

    List<FormaPagamento> findByEmpresaIdAndAtivoTrueOrderByNomeAsc(UUID empresaId);
}
