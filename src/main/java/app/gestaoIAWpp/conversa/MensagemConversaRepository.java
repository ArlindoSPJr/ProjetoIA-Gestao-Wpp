package app.gestaoIAWpp.conversa;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface MensagemConversaRepository extends Repository<MensagemConversa, UUID> {

    MensagemConversa save(MensagemConversa mensagem);
}
