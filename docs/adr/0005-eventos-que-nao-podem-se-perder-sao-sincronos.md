# Evento entre módulos que não pode se perder é síncrono, na mesma transação

Quando o cliente finaliza o pedido, o módulo `pedido` precisa fazer a `conversa` abrir um chamado para o atendente, sem que o `pedido` dependa da `conversa`. Um pedido sem chamado é um pedido que o atendente nunca vê. Decidimos que esse tipo de evento (`PedidoFinalizado` e os que vierem com a mesma exigência) é publicado e tratado de forma síncrona, por um listener que roda antes do commit, na mesma transação de quem publica: o pedido e o chamado são gravados juntos, ou nenhum dos dois. A notificação em tempo real ao atendente sai depois do commit e é só "melhor esforço"; a fonte da verdade é a consulta dos chamados abertos, que recupera o que a notificação perdeu.

## Considered Options

- **`@ApplicationModuleListener` (assíncrono, depois do commit)**: é o padrão sugerido no CLAUDE.md para fluxos assíncronos. Rejeitado para este caso porque uma queda da aplicação entre o commit do pedido e o tratamento do evento deixa o pedido sem chamado.
- **Registro de eventos do Modulith (`spring-modulith-events-jdbc`)**: grava o evento e o reenvia depois de uma queda. Rejeitado por agora: traz dependência e tabela novas e exige tratamento idempotente, para resolver o que a transação única já resolve.

## Consequences

- Uma falha no listener desfaz também a operação de quem publicou (ex.: o pedido não é finalizado se o chamado não puder ser aberto). Isso é o desejado.
- `@ApplicationModuleListener` continua valendo para reações que podem se atrasar ou ser repetidas, como notificações.
- Se um listener síncrono ficar lento ou chamar serviço externo, a decisão deve ser revista (registro de eventos do Modulith).
