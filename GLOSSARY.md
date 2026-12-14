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

## Conhecimento da loja

**Dono da loja**:
Quem administra a empresa no sistema e cadastra os documentos da loja. Não é o cliente que conversa pelo WhatsApp.
_Evitar_: usuário, admin

**Extração**:
Transformar um PDF ou uma imagem enviada pelo dono da loja em texto, que ele revisa e corrige antes de cadastrar. Só o texto revisado entra na base de conhecimento.
_Evitar_: OCR, leitura

**Estruturação**:
Organizar em seções, com títulos, um texto que o dono da loja colou sem estrutura, sem alterar, remover nem reordenar nenhuma palavra. O dono revisa o resultado antes de cadastrar, como na extração.
_Evitar_: formatação, reescrita

**Documento da loja**:
Conteúdo enviado pelo dono da loja (texto, PDF ou imagem) com regras e informações da loja, como política de troca, tabela de medidas, prazos e horários. Nunca é fonte de preço nem de estoque.
_Evitar_: arquivo, política (política de troca é um tipo de conteúdo, não o conceito)

**Base de conhecimento**:
O conjunto dos documentos de uma empresa que o agente consulta para responder dúvidas sobre a loja. Cada empresa só enxerga a própria.
_Evitar_: RAG, vector store

**Trecho**:
Parte de um documento da loja que a consulta à base de conhecimento devolve ao agente.
_Evitar_: chunk

## Pedido e atendimento

**Carrinho**:
Os itens que o cliente está juntando para comprar. Continua aberto até o pedido ser pago; só então é dado como convertido.
_Evitar_: cesta, sacola

**Pedido**:
O pedido de compra que o cliente finaliza com o bot: o carrinho mais o endereço de entrega e a forma de pagamento. Nasce aguardando validação do atendente.
_Evitar_: compra, venda, ordem

**Pedido completo**:
Pedido com pelo menos um item no carrinho, uma forma de entrega e uma forma de pagamento ativas da empresa, e o endereço quando a forma de entrega exige. Só um pedido completo pode ser finalizado e chamar o atendente.
_Evitar_: pedido válido, pedido pronto

**Pendência**:
Um dado que falta ou está inválido e impede o pedido de ser finalizado (ex.: forma de pagamento, CEP inválido). Quem aponta é o sistema, todas de uma vez; o bot só pede ao cliente.
_Evitar_: erro, falta

**Resumo do pedido**:
O que o bot mostra antes de finalizar: itens, total sem frete, forma de entrega, endereço de entrega e forma de pagamento, com os dados como o cliente escreveu. O pedido só é finalizado depois de o cliente confirmar o resumo; se algum dado mudar depois da confirmação, o cliente confirma o resumo atualizado.
_Evitar_: revisão, carrinho final

**Atendente**:
A pessoa da loja que valida o pedido e assume a conversa quando o bot não deve ou não consegue seguir.
_Evitar_: operador, humano, agente (agente é a IA)

**Conversa**:
O atendimento de um cliente pelo WhatsApp, com um estado que diz quem responde: o bot ou o atendente.
_Evitar_: chat, sessão, ticket

**Chamado**:
O registro de que uma conversa precisa de um atendente, com o motivo (pedido finalizado, cliente pediu, falha técnica). Uma conversa tem no máximo um chamado aberto.
_Evitar_: handoff, transbordo, ticket

**Forma de entrega**:
Um jeito de o cliente receber o pedido que a empresa oferece (ex.: entrega própria, retirada na loja). Cada empresa cadastra as suas.
_Evitar_: frete, envio, modalidade

**Forma de pagamento**:
Um meio de pagamento que a empresa aceita (ex.: Pix, cartão por link, dinheiro). O bot só registra a preferência do cliente, nunca dados de pagamento.
_Evitar_: meio de pagamento, método de pagamento
