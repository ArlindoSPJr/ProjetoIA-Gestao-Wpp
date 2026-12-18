package app.gestaoIAWpp.conversa;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Sem {@code findById}: leitura de chamado sempre filtra pela empresa (RN16a). */
interface ChamadoRepository extends Repository<Chamado, UUID> {

    Chamado save(Chamado chamado);

    Optional<Chamado> findByConversaIdAndEmpresaIdAndStatus(UUID conversaId, UUID empresaId, StatusChamado status);

    List<Chamado> findByEmpresaIdAndStatusOrderByCriadoEmAsc(UUID empresaId, StatusChamado status);

    /** Todos os chamados das conversas pedidas, do mais recente para o mais antigo (o primeiro de cada conversa é o último). */
    List<Chamado> findByEmpresaIdAndConversaIdInOrderByCriadoEmDesc(UUID empresaId, Collection<UUID> conversaIds);

    /**
     * O chamado mais recente da conversa, aberto ou atendido (o encerrado não conta, RN13), com os motivos no mesmo SELECT (sem uma segunda consulta
     * para a coleção preguiçosa).
     */
    @EntityGraph(attributePaths = "motivos")
    @Query("""
            SELECT c FROM Chamado c
            WHERE c.id = (SELECT u.id FROM Chamado u
                          WHERE u.conversaId = :conversaId AND u.empresaId = :empresaId
                            AND u.status IN (app.gestaoIAWpp.conversa.StatusChamado.ABERTO,
                                             app.gestaoIAWpp.conversa.StatusChamado.ATENDIDO)
                          ORDER BY u.criadoEm DESC LIMIT 1)
            """)
    Optional<Chamado> maisRecenteDaConversa(@Param("empresaId") UUID empresaId, @Param("conversaId") UUID conversaId);

    /**
     * Passa o chamado {@code ABERTO} da conversa a {@code ATENDIDO} (assumir, RN07) e devolve o id; vazio se não havia
     * chamado aberto. Sem {@code @Modifying}: o {@code RETURNING} devolve valor.
     */
    @Query(nativeQuery = true, value = """
            UPDATE chamado SET status = 'ATENDIDO'
            WHERE conversa_id = :conversaId AND empresa_id = :empresaId AND status = 'ABERTO'
            RETURNING id
            """)
    Optional<UUID> atenderAberto(@Param("empresaId") UUID empresaId, @Param("conversaId") UUID conversaId);

    /**
     * Encerra os chamados {@code ABERTO} e {@code ATENDIDO} da conversa (RN11) e devolve os ids; lista vazia se não
     * havia nenhum. Sem {@code @Modifying}: o {@code RETURNING} devolve valor.
     */
    @Query(nativeQuery = true, value = """
            UPDATE chamado SET status = 'ENCERRADO'
            WHERE conversa_id = :conversaId AND empresa_id = :empresaId AND status IN ('ABERTO', 'ATENDIDO')
            RETURNING id
            """)
    List<UUID> encerrarDaConversa(@Param("empresaId") UUID empresaId, @Param("conversaId") UUID conversaId);
}
