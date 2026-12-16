package app.gestaoIAWpp.conversa;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Sem {@code findById}: leitura de chamado sempre filtra pela empresa (RN16a). */
interface ChamadoRepository extends Repository<Chamado, UUID> {

    Chamado save(Chamado chamado);

    Optional<Chamado> findByConversaIdAndEmpresaIdAndStatus(UUID conversaId, UUID empresaId, StatusChamado status);

    List<Chamado> findByEmpresaIdAndStatusOrderByCriadoEmAsc(UUID empresaId, StatusChamado status);

    /** Todos os chamados das conversas pedidas, do mais recente para o mais antigo (o primeiro de cada conversa é o último). */
    List<Chamado> findByEmpresaIdAndConversaIdInOrderByCriadoEmDesc(UUID empresaId, Collection<UUID> conversaIds);
}
