package app.gestaoIAWpp.conversa;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Sem {@code findById}: leitura de conversa sempre filtra pela empresa (RN16a). */
interface ConversaRepository extends Repository<Conversa, UUID> {

    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO conversa (empresa_id, cliente_id, estado)
            VALUES (:empresaId, :clienteId, 'BOT')
            ON CONFLICT DO NOTHING
            """)
    int inserirSeNaoExiste(@Param("empresaId") UUID empresaId, @Param("clienteId") UUID clienteId);

    /**
     * A conversa do cliente, lida com trava de escrita na linha ({@code SELECT ... FOR UPDATE}). Quem lê para alterar
     * (mensagem do cliente, chamar atendente) segura a linha até o commit: o UPDATE condicional do {@link #assumir}
     * espera por ela, e quem lê depois enxerga o estado novo (READ COMMITTED). Sem a trava, a escrita da entidade
     * carregada antes do assumir devolveria o estado antigo à linha.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Conversa> findByEmpresaIdAndClienteIdAndEstadoNot(UUID empresaId, UUID clienteId, EstadoConversa estado);

    Optional<Conversa> findByEmpresaIdAndId(UUID empresaId, UUID id);

    List<Conversa> findByEmpresaIdAndIdIn(UUID empresaId, Collection<UUID> ids);

    /**
     * Conversas do quadro (RN01): aguardando humano e humano sempre; bot só se o cliente escreveu em {@code desde} ou
     * depois (o limite entra); encerrada nunca.
     */
    @Query("""
            select c from Conversa c
            where c.empresaId = :empresaId
              and (c.estado in (app.gestaoIAWpp.conversa.EstadoConversa.AGUARDANDO_HUMANO,
                                app.gestaoIAWpp.conversa.EstadoConversa.HUMANO)
                   or (c.estado = app.gestaoIAWpp.conversa.EstadoConversa.BOT
                       and c.ultimaMensagemClienteEm >= :desde))
            """)
    List<Conversa> doQuadro(@Param("empresaId") UUID empresaId, @Param("desde") OffsetDateTime desde);

    /**
     * Assume a conversa (RN07): o UPDATE é condicional ao estado AGUARDANDO_HUMANO e à empresa, então de dois
     * atendentes simultâneos só um afeta a linha. Devolve o {@code cliente_id} da conversa assumida (para o evento) ou
     * vazio se ela não está aguardando (ou é de outra empresa). Sem {@code @Modifying}: o {@code RETURNING} devolve
     * valor.
     */
    @Query(nativeQuery = true, value = """
            UPDATE conversa SET estado = 'HUMANO'
            WHERE id = :conversaId AND empresa_id = :empresaId AND estado = 'AGUARDANDO_HUMANO'
            RETURNING cliente_id
            """)
    Optional<UUID> assumir(@Param("empresaId") UUID empresaId, @Param("conversaId") UUID conversaId);

    /**
     * Devolve a conversa ao bot (RN11): só uma conversa em {@code HUMANO} ou {@code AGUARDANDO_HUMANO} muda; em
     * {@code BOT} (ou {@code ENCERRADA}) o UPDATE não afeta linha. Devolve o id da conversa que mudou, ou vazio.
     * Sem {@code @Modifying}: o {@code RETURNING} devolve valor.
     */
    @Query(nativeQuery = true, value = """
            UPDATE conversa SET estado = 'BOT'
            WHERE id = :conversaId AND empresa_id = :empresaId AND estado IN ('HUMANO', 'AGUARDANDO_HUMANO')
            RETURNING id
            """)
    Optional<UUID> devolverAoBot(@Param("empresaId") UUID empresaId, @Param("conversaId") UUID conversaId);

    boolean existsByEmpresaIdAndId(UUID empresaId, UUID id);

    /** Mensagens, chamados e motivos saem pelo {@code ON DELETE CASCADE} da V8: é um DELETE em massa. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Conversa c where c.empresaId = :empresaId")
    int apagarDaEmpresa(@Param("empresaId") UUID empresaId);
}
