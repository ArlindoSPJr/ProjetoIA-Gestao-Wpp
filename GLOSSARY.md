# Gestão WhatsApp

Atendimento de uma loja pelo WhatsApp: um agente de IA atende o cliente usando ferramentas do sistema de gestão, que é a fonte da verdade sobre produtos, carrinho e pedidos.

## Agente

**Turno**:
Tudo o que o agente faz entre receber uma mensagem do cliente e devolver uma resposta, incluindo as várias chamadas ao modelo e às ferramentas.
_Evitar_: rodada, requisição

**Erro de negócio**:
Recusa de uma regra da loja ou de um dado inválido enviado pelo modelo (ex.: estoque insuficiente, variante inexistente, quantidade inválida). O agente explica o problema ao cliente e o atendimento continua.
_Evitar_: erro de domínio, erro do modelo, erro de validação

**Falha técnica**:
Erro que não é regra da loja (banco fora do ar, bug). O turno é interrompido, o cliente recebe a mensagem de fallback e o detalhe fica só no log.
_Evitar_: erro de infraestrutura, erro interno

**Fallback**:
A mensagem fixa que o cliente recebe quando o turno não termina bem, avisando que um atendente vai ajudar.
_Evitar_: mensagem de erro
