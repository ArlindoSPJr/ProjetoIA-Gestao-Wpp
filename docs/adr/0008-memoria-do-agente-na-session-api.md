# Memória do agente na Session API do Spring AI

A memória do agente ficava em RAM, numa janela de 20 mensagens (`MessageWindowChatMemory` com `MessageChatMemoryAdvisor`): sumia no reinício, descartava o começo da conversa e, com a janela cheia, derrubava o cache do histórico entre turnos. O Spring AI 2.1 depreciou essas classes, com remoção prevista na 3.0, em favor da Session API (`spring-ai-session`, `spring-ai-session-advisor` e `spring-ai-session-jdbc`). Decidimos usá-la: ela persiste no Postgres e compacta em turnos inteiros no fim do turno, e nós escrevemos só o que é da loja, ou seja, a extração das notas e a regra de quando a memória é apagada.

## Considered Options

- **Memória própria sobre as classes depreciadas**: controle total e nenhuma dependência nova, mas reescreve persistência e compactação que a biblioteca já traz, em cima de tipos que serão removidos. Rejeitada.
- **Repositório de sessão próprio, com `empresa_id`**: seguiria o ADR 0006 à risca, mas exige manter por nossa conta o armazenamento do log e a sua concorrência. Rejeitado por agora.

## Consequences

- **Exceção ao ADR 0006:** as tabelas da biblioteca não têm `empresa_id` nem chave estrangeira composta. O isolamento vem do dono da sessão, que é o `clienteId`: único entre empresas e resolvido sempre pelo sistema, nunca pelo modelo. O id da sessão é novo a cada memória, para uma compactação atrasada não gravar notas na memória seguinte do mesmo cliente. Um teste com clientes de duas empresas prova isso. As tabelas são criadas pelo Flyway, com RLS ligado.
- **O log só acrescenta:** um turno que falha não é mais desfeito na memória. Ele continua no histórico, sem chamada de tool pendente.
- **As notas moram na sessão** e são apagadas com ela: não existe memória do cliente entre compras.
