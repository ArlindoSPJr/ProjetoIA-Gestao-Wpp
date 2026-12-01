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
