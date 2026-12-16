package app.gestaoIAWpp.conversa;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface MensagemConversaRepository extends Repository<MensagemConversa, UUID> {

    MensagemConversa save(MensagemConversa mensagem);

    /** A última mensagem do autor na conversa; quem chama já filtrou a conversa pela empresa. */
    Optional<MensagemConversa> findFirstByConversaIdAndAutorOrderByCriadoEmDesc(UUID conversaId, AutorMensagem autor);

    /**
     * A(s) mensagem(ns) mais recente(s) de cada conversa pedida, de qualquer autor; só conversas da empresa. Em empate
     * na data volta mais de uma da mesma conversa: quem chama escolhe uma.
     */
    @Query("""
            select m from MensagemConversa m
            where m.conversaId in :conversaIds
              and exists (select c.id from Conversa c where c.id = m.conversaId and c.empresaId = :empresaId)
              and m.criadoEm = (select max(m2.criadoEm) from MensagemConversa m2 where m2.conversaId = m.conversaId)
            """)
    List<MensagemConversa> ultimasDasConversas(@Param("empresaId") UUID empresaId,
            @Param("conversaIds") Collection<UUID> conversaIds);
}
