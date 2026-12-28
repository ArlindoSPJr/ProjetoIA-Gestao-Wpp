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

**Memória do agente**:
O que o agente enxerga da conversa com um cliente ao responder: as notas e os turnos recentes, palavra por palavra. É apagada inteira quando o pedido é finalizado ou quando o cliente fica muito tempo sem escrever. Não é o registro de mensagens que o atendente lê.
_Evitar_: histórico, contexto, sessão

**Notas**:
O que o agente guarda, em campos fixos, da parte da conversa que saiu da memória (ex.: o que o cliente procura, o que descartou, entrega, pagamento e endereço informados). Fazem parte da memória do agente e são apagadas junto com ela: nada passa para a próxima compra. Nunca têm preço, estoque, carrinho nem situação do pedido, que vêm sempre do sistema de gestão.
_Evitar_: resumo (resumo do pedido é outra coisa), anotações, preferências

**Compactação**:
Trocar os turnos mais antigos da memória do agente por notas, mantendo os mais recentes palavra por palavra.
_Evitar_: sumarização, limpeza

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
Os itens que o cliente está juntando para comprar. Fica convertido quando o cliente finaliza o pedido; a partir daí o bot não o mostra mais e uma nova compra começa num carrinho novo.
_Evitar_: cesta, sacola

**Pedido**:
O pedido de compra que o cliente finaliza com o bot: o carrinho mais o endereço de entrega e a forma de pagamento. Nasce aguardando validação do atendente. Tem um número sequencial dentro da empresa (ex.: #1042), que a loja e o cliente usam para se referir a ele.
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
O registro de que uma conversa precisa de um atendente, com o motivo (pedido finalizado, cliente pediu, falha técnica). Uma conversa tem no máximo um chamado aberto. Fica atendido quando um atendente assume a conversa e encerrado quando o pedido dele é concluído ou cancelado, e a conversa volta ao bot.
_Evitar_: handoff, transbordo, ticket

**Assumir**:
O atendente passa a ser quem responde uma conversa que aguarda atendente. O chamado aberto dela fica atendido.
_Evitar_: pegar, aceitar, transferir

**Painel do atendente**:
Onde a loja acompanha as conversas por estado (aguardando atendente, com atendente, com o bot) e vê o carrinho e o pedido de cada cliente.
_Evitar_: inbox, dashboard, kanban (kanban é o formato da tela, não o conceito)

**Frete**:
O valor que a loja cobra para entregar o pedido no endereço do cliente, informado pelo atendente antes de validar. Pode ser zero; não existe na retirada na loja.
_Evitar_: taxa de entrega, envio (forma de entrega é o jeito de receber, não o valor)

**Total do pedido**:
A soma dos itens com o frete, fixada quando o atendente valida o pedido. Antes da validação o pedido ainda não tem total, só a soma dos itens.
_Evitar_: valor final, preço final

**Validar**:
O atendente confere o pedido, informa o frete quando há entrega, e o libera para pagamento: o pedido passa a aguardar pagamento.
_Evitar_: aprovar, confirmar (confirmar é o que o cliente faz com o resumo)

**Cancelar pedido**:
O atendente desiste de um pedido que ainda aguarda validação: os itens voltam ao estoque e a conversa volta ao bot. Pedido que já aguarda pagamento não pode ser cancelado.
_Evitar_: recusar, excluir

**Concluir pedido**:
O atendente dá por encerrado um pedido que aguardava pagamento, depois de receber o pagamento; a conversa volta ao bot.
_Evitar_: finalizar (finalizar é o cliente fechando o pedido com o bot), fechar

**Forma de entrega**:
Um jeito de o cliente receber o pedido que a empresa oferece (ex.: entrega própria, retirada na loja). Cada empresa cadastra as suas.
_Evitar_: frete, envio, modalidade

**Forma de pagamento**:
Um meio de pagamento que a empresa aceita (ex.: Pix, cartão por link, dinheiro). O bot só registra a preferência do cliente, nunca dados de pagamento.
_Evitar_: meio de pagamento, método de pagamento

## Catálogo

**Produto**:
O que a loja vende, com nome, descrição e opções (ex.: Camisa Básica com Cor e Tamanho). O cliente não compra o produto em si, compra uma das suas variantes.
_Evitar_: item, mercadoria, SKU

**Variante**:
Uma combinação de valores das opções de um produto (ex.: Camisa Básica Preta · M), com preço e estoque próprios. É o que entra no carrinho.
_Evitar_: SKU, modelo, versão

**Categoria**:
Um agrupamento de produtos que a empresa cria e nomeia (ex.: Camisas, Acessórios). É opcional: um produto pode não ter categoria.
_Evitar_: tipo, seção, departamento

**Estoque**:
Quantas unidades de uma variante ainda podem ser vendidas. Uma unidade que vai para um carrinho sai do estoque.
_Evitar_: saldo, inventário

**Estoque baixo**:
Situação de um produto com alguma variante ativa que tem estoque acima de zero e igual ou abaixo do limite que a empresa configurou.
_Evitar_: estoque crítico, acabando

**Esgotado**:
Situação de um produto em que todas as variantes ativas estão com estoque zero.
_Evitar_: sem estoque, indisponível

**Ajustar estoque**:
O atendente corrige o estoque de uma ou mais variantes de um produto, informando o novo valor.
_Evitar_: repor, movimentar estoque

**Item indisponível**:
Item de um carrinho ou de um pedido cuja variante ou produto foi desativado depois de entrar nele. Não pode mais ser comprado: fica fora do total do carrinho e impede finalizar e validar o pedido.
_Evitar_: item removido, item excluído, item arquivado

**Limite de estoque baixo**:
Quantidade, configurada por cada empresa, abaixo da qual (inclusive) uma variante ativa conta como estoque baixo. Zero desliga o aviso.
_Evitar_: estoque mínimo, ponto de reposição
