# Aba de Pedidos do painel do atendente
Status: aprovada (2026-12-17)

## Problema e objetivo
Hoje o atendente só vê um pedido pelo painel lateral de uma conversa, e nada no sistema muda o status de um pedido depois que o bot o finaliza: ele fica para sempre em `AGUARDANDO_VALIDACAO`, a conversa fica presa em `HUMANO` e o carrinho continua `ABERTO`, misturando os itens do pedido antigo com a próxima compra.

Esta feature cria a aba **Pedidos** do painel (protótipo no Doop, canvas `LbzmZ7XI1L`, frame `jjXDVKpwIw` "Pedidos · lista + validação"):
- a lista paginada dos pedidos da empresa, do mais novo para o mais antigo, com filtro por status;
- o painel do pedido, com itens, forma de entrega, status e total;
- as ações **Validar** (com o frete), **Cancelar pedido** e **Concluir pedido**.

Cancelar e concluir encerram o atendimento daquele pedido: a conversa volta ao bot e o cliente pode comprar de novo num carrinho novo.

## Fora do escopo
- Busca, botão "Filtrar", cards de estatística e contador no menu (estão no protótipo, ficam para depois).
- Qualquer mensagem ao cliente (validar, cancelar e concluir não avisam o cliente).
- Editar itens do pedido (o botão "Editar itens" do protótipo não entra).
- Atualização da lista em tempo real: a aba Pedidos não usa SSE.
- Limpar a memória do agente quando a conversa volta ao bot e um "Encerrar atendimento" geral (conversa sem pedido): issue separada.
- Status `EXPIRADO`, telas de Clientes e Produtos, login.
- Cópia dos itens no pedido: os itens continuam vindo do carrinho, com o preço atual da variante.

## Fluxos

### Lista e seleção
```mermaid
flowchart TD
    A[Atendente clica em Pedidos no menu] --> B[GET /api/pedidos?status=&pagina=0]
    B --> C{Resposta}
    C -- 200 com pedidos --> D[Tabela com 10 linhas e rodapé 1–10 de N]
    C -- 200 vazia --> E[Nenhum pedido]
    C -- 400 status ou página inválidos --> F[Mensagem de falha de carga]
    C -- falha de rede ou 5xx --> F
    D --> G[Troca de aba] --> H[GET com o status da aba e pagina=0] --> C
    D --> I[Anterior ou Próxima] --> J[GET com a página nova] --> C
    D --> K[Clique numa linha] --> L[GET /api/pedidos/id]
    L -- 200 --> M[Painel com o pedido e os botões do status]
    L -- 404 --> N[Painel volta ao estado vazio e a lista recarrega]
    L -- outra falha --> O[Mensagem de falha no painel]
```

### Validar
```mermaid
flowchart TD
    A[POST /api/pedidos/id/validar com frete] --> B{Pedido da empresa existe?}
    B -- não --> E404[404 Pedido não encontrado]
    B -- sim --> C{Status AGUARDANDO_VALIDACAO?}
    C -- não --> E409[409 Este pedido não está aguardando validação]
    C -- sim --> D{Forma de entrega exige endereço?}
    D -- sim --> F{Frete informado, de 0 a 99.999,99, até 2 casas?}
    F -- não --> E400[400 erro do frete]
    D -- não --> G{Frete informado?}
    G -- sim --> E400
    G -- não --> H[frete = nulo]
    F -- sim --> I[Total = soma dos itens a preço atual + frete]
    H --> I
    I --> J[UPDATE condicional: status AGUARDANDO_PAGAMENTO, frete, valor_total<br/>WHERE status = AGUARDANDO_VALIDACAO]
    J -- 0 linhas, outro atendente mexeu antes --> E409
    J -- 1 linha --> K[200 com o pedido atualizado<br/>conversa e chamado não mudam, nenhum evento SSE]
```

### Cancelar e concluir
```mermaid
flowchart TD
    A[POST cancelar ou concluir] --> B[UPDATE condicional do pedido<br/>cancelar: AGUARDANDO_VALIDACAO para CANCELADO<br/>concluir: AGUARDANDO_PAGAMENTO para CONCLUIDO]
    B -- 0 linhas --> C{Pedido existe na empresa?}
    C -- não --> E404[404 Pedido não encontrado]
    C -- sim --> E409[409 status não permite a ação]
    B -- 1 linha, cancelar --> D[Carrinho CONVERTIDO para ABANDONADO<br/>devolve o estoque dos itens]
    D -- carrinho não estava CONVERTIDO --> X[Falha técnica: rollback de tudo]
    D --> P1[Publica PedidoCancelado]
    B -- 1 linha, concluir --> P2[Publica PedidoConcluido]
    P1 --> L[Listener síncrono do conversa, mesma transação]
    P2 --> L
    L --> M[Conversa HUMANO ou AGUARDANDO_HUMANO volta a BOT<br/>chamados ABERTO ou ATENDIDO viram ENCERRADO]
    M -- algo mudou --> N[Publica CHAMADO_ENCERRADO, sai no SSE depois do commit]
    M -- nada mudou --> O[Nenhum evento]
    L -- falha --> X
    N --> R[200 com o pedido atualizado]
    O --> R
```

### Finalizar (bot) com o carrinho convertido
```mermaid
flowchart TD
    A[Tool finalizar_pedido] --> B[Regras atuais RN01–RN05 do pedido]
    B -- recusado --> E[Erro de negócio ao modelo, nada muda]
    B -- ok --> C[Grava o pedido]
    C --> D[Carrinho ABERTO para CONVERTIDO]
    D -- carrinho não estava ABERTO --> X[Falha técnica: rollback]
    D --> F[Publica PedidoFinalizado: abre o chamado, como hoje]
    F --> G[Próximo item adicionado cria um carrinho ABERTO novo]
```

### Ação no painel e recarga única
```mermaid
flowchart TD
    A[Clique em Validar, Confirmar cancelamento ou Concluir pedido] --> B[Botões desabilitados, POST]
    B -- 200 --> C[Painel passa a mostrar o corpo da resposta, sem GET do detalhe]
    C --> D[Lista recarrega uma vez]
    B -- 409 --> E[Mostra o erro do corpo, recarrega o detalhe e a lista]
    B -- 404 --> F[Fecha o painel, recarrega a lista]
    B -- 400 do frete --> G[Mostra o erro abaixo do campo de frete]
    B -- outra falha --> H[Mensagem genérica]
    D --> I[A aba Pedidos não ouve o SSE: nenhum evento recarrega a lista de novo]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class PedidoController {
        +listar(status, pagina) PaginaPedidos
        +detalhe(id) PedidoDetalhe
        +validar(id, ValidarPedidoRequest) PedidoDetalhe
        +cancelar(id) PedidoDetalhe
        +concluir(id) PedidoDetalhe
    }
    class PedidoService {
        +listar(empresaId, status, pagina) PaginaPedidos
        +detalhe(empresaId, id) Optional~PedidoDetalhe~
        +validar(empresaId, id, frete) PedidoDetalhe
        +cancelar(empresaId, id) PedidoDetalhe
        +concluir(empresaId, id) PedidoDetalhe
        ~finalizar() converte o carrinho
    }
    class PedidoRepository {
        <<interface>>
        +pagina(empresaId, status, Pageable) List~Pedido~
        +contar(empresaId, status) long
        +validar(empresaId, id, frete, total) Optional~UUID~
        +cancelar(empresaId, id) Optional~UUID~
        +concluir(empresaId, id) Optional~UUID~
    }
    class Pedido {
        +frete BigDecimal
        +valorTotal BigDecimal
    }
    class CarrinhoService {
        +converter(empresaId, carrinhoId)
        +abandonar(empresaId, carrinhoId)
        +resumos(empresaId, carrinhoIds) Map
        ~reiniciarDemo() ABERTO e CONVERTIDO
    }
    class ConversaService {
        +aoCancelarPedido(PedidoCancelado)
        +aoConcluirPedido(PedidoConcluido)
    }
    class ChamadoRepository {
        +encerrarDaConversa(empresaId, conversaId) List~UUID~
        ~maisRecenteDaConversa() sem ENCERRADO
    }
    class ConversaRepository {
        +devolverAoBot(empresaId, clienteId) Optional~UUID~
    }
    class ClienteResumo {
        +nomeExibido() String
    }
    class PedidoDetalhe
    class PaginaPedidos
    class PedidoNaLista
    class ItemPedido
    class PedidoCancelado
    class PedidoConcluido
    class PedidoNaoEncontradoException
    class StatusPedidoNaoPermiteException
    class FreteInvalidoException
    PedidoController --> PedidoService
    PedidoService --> PedidoRepository
    PedidoService --> CarrinhoService
    PedidoService --> ClienteResumo
    PedidoService ..> PedidoCancelado : publica
    PedidoService ..> PedidoConcluido : publica
    ConversaService ..> PedidoCancelado : ouve
    ConversaService ..> PedidoConcluido : ouve
    ConversaService --> ChamadoRepository
    ConversaService --> ConversaRepository
    PaginaPedidos --> PedidoNaLista
    PedidoDetalhe --> ItemPedido
```

### Sequência do fluxo principal (cancelar)
```mermaid
sequenceDiagram
    participant UI as PedidosPage
    participant C as PedidoController
    participant P as PedidoService
    participant PR as PedidoRepository
    participant K as CarrinhoService
    participant CV as ConversaService
    participant SSE as CanalAtendimento
    UI->>C: POST /api/pedidos/{id}/cancelar
    C->>P: cancelar(empresaId, id)
    P->>PR: cancelar(empresaId, id) UPDATE ... RETURNING
    PR-->>P: carrinhoId
    P->>K: abandonar(empresaId, carrinhoId)
    K-->>P: estoque devolvido
    P->>CV: PedidoCancelado (síncrono, mesma transação)
    CV->>CV: conversa para BOT, chamados para ENCERRADO
    CV-->>P: publica EventoAtendimento CHAMADO_ENCERRADO
    P-->>C: PedidoDetalhe
    C-->>UI: 200 PedidoDetalhe
    Note over SSE: depois do commit envia CHAMADO_ENCERRADO<br/>só o quadro de Atendimentos ouve
    UI->>C: GET /api/pedidos?status=&pagina= (uma vez)
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `PedidoController` | Lista, detalhe e as três ações sob `/api/pedidos`, com a empresa do `EmpresaAtual` e erros `{"erro": ...}`. | REST | existente |
| `ValidarPedidoRequest` | Corpo do validar: `frete` (número ou nulo). | REST | nova |
| `PedidoService` | Regras da lista, do detalhe e das transições de status; total gravado na validação; converte o carrinho no finalizar. | domínio | existente |
| `PedidoRepository` | Página e contagem por empresa e status; as três transições como `UPDATE ... RETURNING` condicional. | persistência | existente |
| `Pedido` | Ganha `frete` e `valorTotal` (nuláveis). | persistência | existente |
| `PaginaPedidos` | `pedidos`, `pagina`, `totalPedidos`. | API do `pedido` | nova |
| `PedidoNaLista` | Linha da tabela: `id`, `numero`, `cliente`, `quantidadeItens`, `total`, `status`, `criadoEm`. | API do `pedido` | nova |
| `PedidoDetalhe` | Superset do `PedidoResumo` para o painel: mais `exigeEndereco`, `endereco`, `cliente`, `criadoEm`, `itens`, `quantidadeItens`, `subtotalItens`, `frete`, `total`. | API do `pedido` | nova |
| `ItemPedido` | `varianteId`, `nome` (nome completo da variante), `precoUnitario`, `quantidade`, `subtotal`. | API do `pedido` | nova |
| `PedidoCancelado`, `PedidoConcluido` | Eventos `(pedidoId, empresaId, clienteId)`, ouvidos de forma síncrona (ADR 0005). | API do `pedido` | novas |
| `PedidoNaoEncontradoException` | 404 do pedido inexistente ou de outra empresa (`ErroDeNegocio`). | API do `pedido` | nova |
| `StatusPedidoNaoPermiteException` | 409 da ação que o status atual não permite (`ErroDeNegocio`), com a mensagem da ação. | API do `pedido` | nova |
| `FreteInvalidoException` | 400 do frete ausente, proibido ou fora da faixa (`ErroDeNegocio`). | API do `pedido` | nova |
| `CarrinhoService` | `converter` (ABERTO→CONVERTIDO), `abandonar` (CONVERTIDO→ABANDONADO e devolve o estoque), `resumos` em lote por id e o reset que devolve ABERTO e CONVERTIDO. | domínio | existente |
| `CarrinhoRepository` | Transições do carrinho por `UPDATE` condicional e leitura em lote por empresa e ids. | persistência | existente |
| `ConversaService` | Dois listeners síncronos que devolvem a conversa ao bot, encerram os chamados e publicam `CHAMADO_ENCERRADO`; quadro e detalhe ignoram chamado `ENCERRADO`. | domínio | existente |
| `ConversaRepository` | `devolverAoBot`: `UPDATE` de `HUMANO`/`AGUARDANDO_HUMANO` para `BOT` com `RETURNING`. | persistência | existente |
| `ChamadoRepository` | `encerrarDaConversa` (`ABERTO`/`ATENDIDO` → `ENCERRADO`, `RETURNING`); `maisRecenteDaConversa` filtra `ABERTO`/`ATENDIDO`. | persistência | existente |
| `StatusChamado`, `TipoEventoAtendimento` | Ganham `ENCERRADO` e `CHAMADO_ENCERRADO`. | API do `conversa` | existentes |
| `ClienteResumo` | `nomeExibido()` (nome, senão nome de perfil, senão telefone), usado pelo `conversa` e pelo `pedido`. | API do `cliente` | existente |
| `App` (front) | Guarda a tela atual (Atendimentos ou Pedidos) em estado React e monta `Sidebar` + a página. | front | nova |
| `PedidosPage` (front) | Cabeçalho, abas, tabela, paginação e painel do pedido. | front | nova |
| `usePedidos`, `usePedidoSelecionado`, `useAcaoPedido` (front) | Carga da página da lista; carga do detalhe descartando resposta atrasada; POST das ações com os tratamentos de erro e a recarga única. | front | novos |
| `PedidoRow`, `Segmented`/`Tab`, `InfoRow`, `CartItem`, `ResumoTotal`, `TextField` (front) | Componentes do protótipo, com CSS Module e só tokens. | front | novos |
| `useEventosPainel` (front) | Passa a ouvir `CHAMADO_ENCERRADO`. | front | existente |

### Patterns
Nenhum: solução simples atende. As transições são `UPDATE` condicionais no repositório (o mesmo recurso já usado no `assumir`), sem máquina de estados nem state pattern.

### Dependências novas
Nenhuma.

### Reuso
- `EmpresaAtual` para a empresa de todo endpoint.
- Padrão do `assumir`: `UPDATE ... RETURNING` condicional e, com 0 linhas, uma consulta separa 404 de 409.
- `ProdutoService.devolverEstoque` e `resumirVariantes` (pela API do `CarrinhoService`), com a ordem de lock carrinho → variante.
- `ClienteService.resumos` para o nome de exibição em lote; a regra do nome passa a morar em `ClienteResumo.nomeExibido()` e o `ConversaService` deixa de ter a sua cópia.
- `CanalAtendimento` sem mudança: o evento novo sai pelo mesmo `@TransactionalEventListener(AFTER_COMMIT)`.
- Front: `Sidebar`, `NavItem` (ganha o ícone `pedidos`), `PageHeader`, `PanelHeader`, `Avatar`, `Badge`, `Button`, `formatarMoeda`, `textoStatusPedido`, `tempoRelativo`, `useAgora`, `ErroApi` e os tokens de `tokens.css`.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Concorrência nas transições | lock pessimista; versão otimista; `UPDATE` condicional | `UPDATE ... WHERE status = <esperado> RETURNING` | O banco decide quem chega primeiro; dois cancelamentos devolvem o estoque uma vez só; mesmo padrão do `assumir`. | sim |
| D02 | Onde fica o total | calcular sempre; gravar no finalizar; gravar na validação | colunas `frete` e `valor_total` gravadas na validação | O atendente confere preço e frete ao validar; antes disso a soma dos itens a preço atual (deriva aceita). | sim, com migração |
| D03 | Itens do pedido | copiar para o pedido; ler do carrinho | ler do carrinho, preço atual da variante | Menos schema agora; o carrinho convertido não muda mais. | sim, com migração |
| D04 | Carrinho depois do finalizar | continuar `ABERTO`; `CONVERTIDO` | `CONVERTIDO` no finalizar; `ABANDONADO` ao cancelar | O próximo pedido do cliente começa num carrinho novo; o bot só mostra o `ABERTO`. | sim |
| D05 | Conversa depois de concluir ou cancelar | ficar em `HUMANO`; voltar ao `BOT` | volta ao `BOT` e os chamados viram `ENCERRADO` (status novo) | Sem isso o bot nunca mais responde o cliente. Listener síncrono: se falhar, a ação inteira é desfeita (ADR 0005). | sim |
| D06 | Recarga dupla | ouvir SSE na aba Pedidos e deduplicar; não ouvir | a aba Pedidos não ouve SSE; a resposta da ação atualiza o painel e a lista recarrega uma vez | Atende ao pedido de não recarregar duas vezes sem lógica de deduplicação. A lista não atualiza sozinha (aceito). | sim |
| D07 | Validar e a conversa | encerrar o chamado ao validar; não mexer | não mexe na conversa nem no chamado; não publica evento | O atendimento continua até o pagamento ser concluído. | sim |
| D08 | Frete | campo separado salvo antes; no corpo do validar | no corpo do validar; obrigatório na entrega, proibido na retirada; 0 a 99.999,99 | Um passo só, sem estado intermediário. | sim |
| D09 | Navegação | react-router; estado React | estado React no `App`, sem router | Duas telas; nenhuma dependência nova. | sim |
| D10 | Página fora do fim | 404; última página; lista vazia | lista vazia com o `totalPedidos` | Sem erro para o front tratar; o rodapé mostra Anterior habilitado. | sim |
| D11 | Confirmação do cancelar | modal; confirmação no próprio botão | 1º clique troca o texto para "Confirmar cancelamento", 2º envia | Sem componente de modal novo. | sim |
| D12 | Trocar de aba | manter a página; voltar à 1ª | volta à página 1 e mantém o painel aberto | A página antiga pode não existir no filtro novo. | sim |
| D13 | Reset da demo | só `ABERTO`; `ABERTO` e `CONVERTIDO` | devolve o estoque dos `ABERTO` e `CONVERTIDO` e apaga todos os carrinhos da empresa | O estoque do pedido não cancelado está preso no carrinho convertido; o `lote.sh` depende do estoque do seed. | sim |

## Regras de negócio
- RN01: A lista traz só os pedidos da empresa atual, do `criado_em` mais recente para o mais antigo (empate: `numero` maior primeiro), 10 por página, páginas a partir de 0. Sem `status`, traz todos os status (inclusive `CANCELADO`); com `status`, só os daquele status. Página além do fim devolve lista vazia com o `totalPedidos`. `status` fora do enum, `pagina` negativa ou não numérica: 400.
- RN02: Cada linha da lista tem número, cliente (nome de exibição: nome, senão nome de perfil, senão telefone), quantidade de itens (soma das quantidades), total, status e data de criação. O total é o `valor_total` gravado; se ainda não foi gravado, a soma dos itens a preço atual.
- RN03: O detalhe é do pedido da empresa atual; inexistente ou de outra empresa devolve 404, sem revelar que existe. Mantém os campos de hoje (`id`, `numero`, `status`, `formaEntrega`, `formaPagamento`) e acrescenta `exigeEndereco`, `endereco` (nulo na retirada), `cliente`, `criadoEm`, `itens`, `quantidadeItens`, `subtotalItens`, `frete` e `total` (o gravado, senão `subtotalItens`).
- RN04: **Validar** só vale de `AGUARDANDO_VALIDACAO` e leva a `AGUARDANDO_PAGAMENTO`, gravando `frete` e `valor_total` = soma dos itens a preço atual + frete (frete nulo conta 0). A ordem das checagens é: 404, 409 (status lido), 400 (frete), `UPDATE` condicional (409 se outro atendente mudou o pedido no meio).
- RN05: **Frete**: obrigatório quando a forma de entrega exige endereço; proibido (precisa vir nulo ou ausente) quando não exige; de 0,00 a 99.999,99, com no máximo 2 casas decimais. Fora disso: 400 com a mensagem do caso.
- RN06: **Cancelar** só vale de `AGUARDANDO_VALIDACAO` e leva a `CANCELADO`: o carrinho do pedido passa de `CONVERTIDO` a `ABANDONADO`, o estoque de cada item volta e `PedidoCancelado` é publicado. Tudo numa transação.
- RN07: **Concluir** só vale de `AGUARDANDO_PAGAMENTO` e leva a `CONCLUIDO`, publicando `PedidoConcluido`. Não mexe no carrinho nem no estoque.
- RN08: Cancelar e concluir são um `UPDATE` condicional; sem linha afetada, 404 se o pedido não existe na empresa, senão 409 ("Este pedido não está aguardando validação." no cancelar, "Este pedido não está aguardando pagamento." no concluir). Duas ações simultâneas no mesmo pedido: uma passa, a outra recebe 409, e o estoque volta uma vez só.
- RN09: Nenhuma ação manda mensagem ao cliente.
- RN10: Ao finalizar, o carrinho do pedido passa de `ABERTO` a `CONVERTIDO` na mesma transação. O bot só vê o carrinho `ABERTO`; o próximo item adicionado cria um carrinho novo. Carrinho que não está `ABERTO` nesse momento é falha técnica (rollback).
- RN11: `PedidoCancelado` e `PedidoConcluido` são ouvidos de forma síncrona pelo `conversa`, na transação da ação: a conversa do cliente em `HUMANO` ou `AGUARDANDO_HUMANO` volta a `BOT` (em `BOT` fica como está) e os chamados `ABERTO` ou `ATENDIDO` da conversa viram `ENCERRADO`. Se algo mudou, publica `CHAMADO_ENCERRADO` (com o id do último chamado encerrado, nulo se nenhum); se nada mudou, nenhum evento. Falha do listener desfaz a ação inteira.
- RN12: Validar não muda a conversa nem o chamado e não publica `EventoAtendimento`.
- RN13: Chamado `ENCERRADO` não conta para o `pedidoId` do card do quadro nem para o detalhe da conversa (`maisRecenteDaConversa`). Um novo `chamarAtendente` depois do encerramento abre chamado novo.
- RN14: O reset da demo devolve o estoque dos carrinhos `ABERTO` e `CONVERTIDO` da empresa e apaga todos os carrinhos dela (inclusive `ABANDONADO`).
- RN15: Botões do rodapé do painel por status: `AGUARDANDO_VALIDACAO` → "Cancelar pedido" e "Validar" (primário); `AGUARDANDO_PAGAMENTO` → "Concluir pedido"; `CONCLUIDO` e `CANCELADO` → nenhum. O campo de frete (tipo preço) só aparece em `AGUARDANDO_VALIDACAO` com entrega que exige endereço.
- RN16: Depois de uma ação com sucesso o painel mostra o corpo da resposta e a lista recarrega exatamente uma vez. A aba Pedidos não abre conexão SSE.

## Critérios de aceite (testáveis)
- CA01: Dado pedidos de duas empresas, quando o atendente abre a aba Pedidos, então vê só os da sua empresa, do mais novo para o mais antigo, 10 por página, com o rodapé "1–10 de N" e Anterior desabilitado na primeira página e Próxima na última.
- CA02: Dado a aba "A validar", quando ela é selecionada, então a lista mostra só `AGUARDANDO_VALIDACAO` e volta para a página 1; as abas são Todos, A validar, A pagar, Concluídos e Cancelados.
- CA03: Dado uma linha, então ela mostra "#N", o cliente com avatar e nome de exibição, a soma das quantidades, o total em reais, o badge do status (`AGUARDANDO_VALIDACAO` espera, `AGUARDANDO_PAGAMENTO` neutro, `CONCLUIDO` ok, `CANCELADO` neutro) e a data de criação.
- CA04: Dado nenhuma seleção, o painel mostra "Selecione um pedido para ver os detalhes"; dado o clique numa linha, o painel mostra "Pedido #N", "cliente · hoje 10:14", o status com "finalizado há X min", Entrega, Pagamento, endereço (se houver), os itens com o nome completo da variante e o resumo com Itens, Frete (só na entrega) e Total.
- CA05: Dado um pedido `AGUARDANDO_VALIDACAO` com entrega, quando o atendente digita o frete, então o Total do resumo é a soma dos itens + o frete digitado; quando clica em Validar, então o pedido vai a `AGUARDANDO_PAGAMENTO` com frete e total gravados e o painel mostra "Concluir pedido".
- CA06: Dado frete ausente na entrega, frete informado na retirada, negativo, acima de 99.999,99 ou com 3 casas, quando valida, então recebe 400 e o painel mostra o erro abaixo do campo, sem mudar o pedido.
- CA07: Dado um pedido `AGUARDANDO_VALIDACAO`, quando o atendente clica em "Cancelar pedido", então o botão vira "Confirmar cancelamento"; no segundo clique o pedido vai a `CANCELADO`, o estoque volta, o carrinho fica `ABANDONADO` e a conversa do cliente volta a `BOT` com o chamado `ENCERRADO`.
- CA08: Dado um pedido `AGUARDANDO_PAGAMENTO`, quando o atendente clica em "Concluir pedido", então o pedido vai a `CONCLUIDO`, a conversa volta a `BOT` com o chamado `ENCERRADO` e o painel fica sem botões.
- CA09: Dado um pedido que outro atendente já mudou, quando a ação é enviada, então recebe 409 com a mensagem, o painel a mostra e recarrega o detalhe e a lista; dado um pedido que sumiu (404), o painel fecha e a lista recarrega.
- CA10: Dado dois cancelamentos simultâneos do mesmo pedido, então um recebe 200 e o outro 409, e o estoque volta uma vez só.
- CA11: Dado uma ação com sucesso, então a lista é buscada exatamente uma vez e o detalhe não é buscado de novo; a aba Pedidos não abre `EventSource`.
- CA12: Dado cancelar ou concluir, então `CHAMADO_ENCERRADO` sai no SSE depois do commit e o quadro de Atendimentos recarrega; dado validar, então nenhum evento de atendimento é publicado.
- CA13: Dado o cliente que finalizou um pedido, quando o bot mostra o carrinho ou o cliente adiciona um item, então o carrinho é novo e vazio antes da adição, e os itens do pedido antigo não mudam.
- CA14: Dado uma conversa cujo único chamado foi encerrado, então o card do quadro vem com `pedidoId` nulo e o detalhe da conversa sem chamado; um novo pedido de atendente abre chamado novo.
- CA15: Dado o reset da demo, então o estoque dos carrinhos `ABERTO` e `CONVERTIDO` volta e a empresa fica sem carrinhos.
- CA16: Dado `status` inválido ou `pagina` negativa na lista, então 400; dado id malformado nas ações, então 400.
- CA17: Dado o menu lateral, quando o atendente clica em Pedidos ou Atendimentos, então a tela troca sem recarregar a página e o item ativo acompanha.

## Matriz de testes
| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA05, RN04 | validar entrega com frete válido | estado | AGUARDANDO_VALIDACAO, entrega, frete 15,00, itens 100,00 → UPDATE com frete 15,00 e total 115,00; detalhe AGUARDANDO_PAGAMENTO | unit (`PedidoServiceTest`) |
| T02 | RN04, RN05 | validar retirada sem frete | partição | retirada, frete nulo, itens 100,00 → total 100,00, frete nulo | unit (`PedidoServiceTest`) |
| T03 | CA06, RN05 | entrega sem frete | erro | entrega, frete nulo → `FreteInvalidoException`, nenhum UPDATE | unit (`PedidoServiceTest`) |
| T04 | CA06, RN05 | retirada com frete | erro | retirada, frete 0,00 → `FreteInvalidoException` | unit (`PedidoServiceTest`) |
| T05 | RN05 | limite inferior aceito | limite | entrega, frete 0,00 → validado, total = itens | unit (`PedidoServiceTest`) |
| T06 | CA06, RN05 | logo abaixo do limite inferior | limite | frete -0,01 → `FreteInvalidoException` | unit (`PedidoServiceTest`) |
| T07 | RN05 | limite superior aceito | limite | frete 99999,99 → validado | unit (`PedidoServiceTest`) |
| T08 | CA06, RN05 | logo acima do limite superior | limite | frete 100000,00 → `FreteInvalidoException` | unit (`PedidoServiceTest`) |
| T09 | CA06, RN05 | casas decimais demais | partição | frete 10,001 → `FreteInvalidoException` | unit (`PedidoServiceTest`) |
| T10 | RN03, RN04 | validar pedido inexistente ou de outra empresa | erro | leitura vazia → `PedidoNaoEncontradoException` | unit (`PedidoServiceTest`) |
| T11 | RN04 | validar pedido fora de AGUARDANDO_VALIDACAO | transição inválida | status lido AGUARDANDO_PAGAMENTO, frete inválido → `StatusPedidoNaoPermiteException` (409 vence o 400) | unit (`PedidoServiceTest`) |
| T12 | CA09, RN04 | corrida no validar | erro | leitura ok, UPDATE condicional devolve vazio → `StatusPedidoNaoPermiteException` | unit (`PedidoServiceTest`) |
| T13 | CA07, RN06 | cancelar com sucesso | estado | UPDATE devolve carrinhoId → `abandonar` chamado, `PedidoCancelado` publicado, detalhe CANCELADO | unit (`PedidoServiceTest`) |
| T14 | RN08 | cancelar sem linha, pedido existe | erro | UPDATE vazio, existe → 409 "Este pedido não está aguardando validação.", sem `abandonar` nem evento | unit (`PedidoServiceTest`) |
| T15 | RN08 | ação sem linha, pedido não existe | erro | UPDATE vazio, não existe → `PedidoNaoEncontradoException` | unit (`PedidoServiceTest`) |
| T16 | CA08, RN07 | concluir com sucesso | estado | UPDATE devolve id → `PedidoConcluido` publicado, carrinho não tocado | unit (`PedidoServiceTest`) |
| T17 | RN08 | concluir sem linha, pedido existe | erro | UPDATE vazio, existe → 409 "Este pedido não está aguardando pagamento." | unit (`PedidoServiceTest`) |
| T18 | CA13, RN10 | finalizar converte o carrinho | estado | finalizar válido → `converter(empresaId, carrinhoId)` chamado depois de gravar | unit (`PedidoServiceTest`) |
| T19 | RN02 | total da linha com valor gravado | decisão | pedido com `valor_total` 115,00 e itens a 120,00 → linha 115,00 | unit (`PedidoServiceTest`) |
| T20 | RN02, RN03 | total sem valor gravado | decisão | `valor_total` nulo, itens 2×49,90 → total 99,80, quantidadeItens 2 | unit (`PedidoServiceTest`) |
| T21 | CA13, RN10 | converter carrinho não ABERTO | erro | UPDATE sem linha → `IllegalStateException` | unit (`CarrinhoServiceTest`) |
| T22 | CA07, RN06 | abandonar devolve o estoque | estado | carrinho CONVERTIDO com 2 itens → `devolverEstoque` de cada item | unit (`CarrinhoServiceTest`) |
| T23 | RN06 | abandonar carrinho não CONVERTIDO | erro | UPDATE sem linha → `IllegalStateException`, nenhum estoque devolvido | unit (`CarrinhoServiceTest`) |
| T24 | CA15, RN14 | reset com ABERTO, CONVERTIDO e ABANDONADO | partição | 3 carrinhos → estoque devolvido só dos 2 primeiros, apaga todos da empresa | unit (`CarrinhoServiceTest`) |
| T25 | CA07, RN11 | listener do cancelar com conversa HUMANO e chamado ATENDIDO | estado | `devolverAoBot` devolve id, `encerrarDaConversa` devolve [c1] → `CHAMADO_ENCERRADO` com chamadoId c1 | unit (`ConversaServiceTest`) |
| T26 | RN11 | listener com conversa já em BOT e sem chamado | decisão | ambos vazios → nenhum evento | unit (`ConversaServiceTest`) |
| T27 | RN11 | conversa já em BOT, chamado aberto sobrando | decisão | `devolverAoBot` vazio, `encerrarDaConversa` [c1] → evento publicado | unit (`ConversaServiceTest`) |
| T28 | CA08, RN11 | listener do concluir | estado | `PedidoConcluido` → mesmo efeito do T25 | unit (`ConversaServiceTest`) |
| T29 | CA14, RN13 | pedidoId do card ignora ENCERRADO | decisão | chamados da conversa só ENCERRADO → card com `pedidoId` nulo | unit (`ConversaServiceTest`) |
| T30 | RN02 | nome de exibição | partição | nome; só nome de perfil; só telefone → cada um o seu | unit (`ClienteResumoTest`) |
| T31 | CA01, RN01 | ordem, desempate, tamanho da página e total | contrato | 12 pedidos (2 com o mesmo `criado_em`) → página 0 com 10 na ordem, `totalPedidos` 12; página 1 com 2 | integração (`PedidoApiIT`) |
| T32 | RN01, D10 | página além do fim | limite | pagina=5 → `pedidos` vazio, `totalPedidos` 12 | integração (`PedidoApiIT`) |
| T33 | CA02, RN01 | filtro por status | partição | status=CANCELADO → só os cancelados; sem status → todos | integração (`PedidoApiIT`) |
| T34 | CA16, RN01 | status inválido | erro | status=EXPIRADO → 400 `{"erro"}` | integração (`PedidoApiIT`) |
| T35 | CA16, RN01 | página negativa | limite | pagina=-1 → 400 | integração (`PedidoApiIT`) |
| T36 | CA01, RN01, RN03 | isolamento por empresa | partição | pedido da empresa B → fora da lista; GET e POST com o id dele → 404 | integração (`PedidoApiIT`) |
| T37 | CA04, RN03 | contrato do detalhe | contrato | GET de pedido com entrega → campos antigos + `exigeEndereco`, `endereco`, `cliente`, `criadoEm`, `itens`, `subtotalItens`, `frete`, `total` | integração (`PedidoApiIT`) |
| T38 | CA05, RN04 | contrato do validar | contrato | POST `{frete: 15.00}` → 200 com AGUARDANDO_PAGAMENTO; colunas gravadas | integração (`PedidoApiIT`) |
| T39 | CA06 | frete inválido e corpo malformado no HTTP | erro | `{frete: -1}` → 400 `{"erro"}`; `{frete: "abc"}` → 400 | integração (`PedidoApiIT`) |
| T40 | CA07, RN06 | contrato do cancelar | contrato | POST → 200 CANCELADO; estoque da variante volta; carrinho ABANDONADO; segundo POST → 409 | integração (`PedidoApiIT`) |
| T41 | RN07 | concluir fora de AGUARDANDO_PAGAMENTO | transição inválida | POST concluir em AGUARDANDO_VALIDACAO → 409 | integração (`PedidoApiIT`) |
| T42 | CA16 | id malformado numa ação | erro | POST /api/pedidos/abc/cancelar → 400 "Id inválido." | integração (`PedidoApiIT`) |
| T43 | CA10, RN08 | dois cancelamentos simultâneos | concorrência | 2 threads → um 200 e um 409; estoque devolvido uma vez | integração (`PedidoRepositoryIT`) |
| T44 | Impacto, D04 | V10: dados e restrições | contrato | Flyway até V9 com pedido e carrinho ABERTO → depois da V10 carrinho CONVERTIDO; CHECK aceita chamado ENCERRADO; CHECK recusa frete -1 | integração (`PedidoRepositoryIT`) |
| T45 | CA13, RN10 | carrinho novo depois do finalizar | estado | finalizar e adicionar item → carrinho ABERTO novo; itens do pedido inalterados; `ver` não mostra o convertido | integração (`PedidoRepositoryIT`) |
| T46 | CA07, RN11 | cancelar devolve a conversa ao bot na mesma transação | estado | conversa HUMANO, chamado ATENDIDO → depois do cancelar BOT e ENCERRADO | integração (`ConversaPedidoIT`) |
| T47 | RN11 | falha no listener desfaz o cancelar | erro | listener lança → pedido segue AGUARDANDO_VALIDACAO e estoque não volta | integração (`ConversaPedidoIT`) |
| T48 | CA12, RN11, RN12 | eventos de atendimento por ação | decisão | cancelar → um `CHAMADO_ENCERRADO`; validar → nenhum `EventoAtendimento` | integração (`ConversaPedidoIT`) |
| T49 | CA14, RN13 | detalhe ignora ENCERRADO e novo chamado abre | estado | concluir, depois `chamarAtendente` → detalhe com o chamado novo ABERTO | integração (`ConversaPedidoIT`) |
| T50 | Impacto | dependências dos módulos | contrato | `pedido` → `cliente` sem ciclo; diagrama regenerado | unit (`ModulosTest`) |
| T51 | CA17 | navegação pelo menu | estado | clicar Pedidos → `PedidosPage`, NavItem ativo; clicar Atendimentos → quadro | unit (Vitest, `App.test.tsx`) |
| T52 | CA01, CA03 | renderização da lista | contrato | página com 2 pedidos → linhas com #N, cliente, itens, R$, badge, data; página vazia → "Nenhum pedido" | unit (Vitest, `PedidosPage.test.tsx`) |
| T53 | CA02, D12 | troca de aba | estado | clicar "Cancelados" na página 2 → GET com status=CANCELADO e pagina=0, painel continua | unit (Vitest, `PedidosPage.test.tsx`) |
| T54 | CA01 | rodapé de paginação | limite | total 37: página 0 "1–10 de 37", Anterior desabilitado; página 3 "31–37 de 37", Próxima desabilitado | unit (Vitest, `PedidosPage.test.tsx`) |
| T55 | RN01 | falha de carga da lista | erro | GET 500 → mensagem de falha | unit (Vitest, `usePedidos.test.ts`) |
| T56 | CA04 | painel vazio e seleção | estado | sem seleção → "Selecione um pedido para ver os detalhes"; clique → detalhe completo | unit (Vitest, `PedidosPage.test.tsx`) |
| T57 | CA04 | resposta atrasada de outro pedido | decisão | selecionar A e depois B, A responde por último → painel mostra B | unit (Vitest, `usePedidoSelecionado.test.ts`) |
| T58 | RN15 | botões por status | partição | AGUARDANDO_VALIDACAO → Cancelar e Validar; AGUARDANDO_PAGAMENTO → Concluir; CONCLUIDO e CANCELADO → nenhum | unit (Vitest, `PainelPedido.test.tsx`) |
| T59 | CA05, RN15 | campo de frete e total ao vivo | decisão | entrega → campo visível, digitar 15 com itens 100 → Total R$ 115,00; retirada → sem campo nem linha Frete | unit (Vitest, `PainelPedido.test.tsx`) |
| T60 | CA07, D11 | confirmação do cancelar | estado | 1º clique → "Confirmar cancelamento" sem POST; 2º → POST cancelar | unit (Vitest, `PainelPedido.test.tsx`) |
| T61 | CA11, RN16 | sucesso: recarga única | contrato | POST 200 → painel com o corpo, 0 GET de detalhe, 1 GET de lista | unit (Vitest, `useAcaoPedido.test.ts`) |
| T62 | CA09 | 409 | erro | POST 409 `{erro}` → mensagem, 1 GET de detalhe e 1 de lista | unit (Vitest, `useAcaoPedido.test.ts`) |
| T63 | CA09 | 404 | erro | POST 404 → painel fecha, 1 GET de lista | unit (Vitest, `useAcaoPedido.test.ts`) |
| T64 | CA06 | 400 do frete | erro | POST validar 400 `{erro}` → erro abaixo do campo | unit (Vitest, `useAcaoPedido.test.ts`) |
| T65 | RN16 | outra falha | erro | falha de rede → mensagem genérica | unit (Vitest, `useAcaoPedido.test.ts`) |
| T66 | RN16 | clique durante o POST | decisão | 2 cliques com POST pendente → 1 POST, botões desabilitados | unit (Vitest, `useAcaoPedido.test.ts`) |
| T67 | CA11 | sem SSE na aba Pedidos | contrato | montar `PedidosPage` → nenhum `EventSource` criado | unit (Vitest, `PedidosPage.test.tsx`) |
| T68 | CA12 | SSE ouve CHAMADO_ENCERRADO | contrato | evento nomeado `CHAMADO_ENCERRADO` → `aoEvento` com tipo e clienteId | unit (Vitest, `useEventosPainel.test.ts`) |
| T69 | CA04 | data do pedido | partição | criado hoje → "hoje 10:14"; outro dia → "16/12 18:02" | unit (Vitest, `formatacao.test.ts`) |

## Casos de borda e erros
- **Vazio:** empresa sem pedidos → "Nenhum pedido"; aba sem pedidos no status → mesma mensagem; pedido sem endereço (retirada) → sem linha de endereço nem de frete.
- **Nulo:** frete nulo na retirada; `valor_total` nulo antes de validar (total = soma dos itens); cliente sem nome nem nome de perfil → telefone.
- **Zero:** frete 0,00 é válido na entrega e grava total = itens.
- **Limites:** frete 0,00 / -0,01 / 99.999,99 / 100.000,00 / 3 casas; página 0, negativa e além do fim.
- **Concorrência:** dois atendentes validando, cancelando ou concluindo o mesmo pedido → um passa, o outro 409; cancelar enquanto o cliente adiciona item → o item vai para o carrinho `ABERTO` novo (o convertido não é mais `ABERTO`).
- **Deriva de preço:** a variante muda de preço depois do finalizar → a lista e o painel mostram o preço novo até a validação; depois, o total gravado (aceito, D03).
- **Variante apagada:** item cujo variante não existe mais → falha técnica, como hoje no resumo do carrinho.
- **Permissão:** pedido de outra empresa → 404 em todos os endpoints, nunca 409.
- **Resposta atrasada:** o painel descarta a resposta do pedido que não está mais selecionado.
- **Rollback:** falha no listener do `conversa` desfaz o cancelamento ou a conclusão inteira, inclusive a devolução de estoque.

## Impacto
- **Banco (migration V10):** `pedido` ganha `frete numeric(12,2)` e `valor_total numeric(12,2)`, ambos nuláveis, com CHECK de 0 a 99.999,99 no frete; índice `(empresa_id, criado_em DESC, numero DESC)` para a lista; o CHECK de `chamado.status` passa a aceitar `ENCERRADO`; os carrinhos referenciados por pedidos existentes passam a `CONVERTIDO`. Os índices parciais `ux_carrinho_aberto_por_cliente` e `ux_chamado_aberto_por_conversa` já filtram `ABERTO` e continuam valendo. Nenhuma tabela nova, então não há RLS novo.
- **Dados existentes:** um cliente que adicionou itens ao mesmo carrinho depois de finalizar (possível hoje) terá esses itens no carrinho convertido; na demo isso é aceito e o reset resolve.
- **APIs públicas:** `GET /api/pedidos/{id}` passa a devolver o `PedidoDetalhe`, superset do corpo atual (o painel de Atendimentos continua funcionando). Novos: `GET /api/pedidos`, `POST /api/pedidos/{id}/validar|cancelar|concluir`. SSE ganha o evento `CHAMADO_ENCERRADO`. `PedidoResumo` e a tool `finalizar_pedido` não mudam.
- **Módulos:** `pedido` passa a depender de `cliente` (tabela do CLAUDE.md e `components.puml` atualizados). `conversa` ouve dois eventos novos do `pedido`.
- **Comportamento do bot:** depois de concluir ou cancelar, o bot volta a responder o cliente; a memória do agente ainda guarda a conversa anterior (issue separada).
- **Front:** `AtendimentosPage` deixa de montar a `Sidebar` (passa para o `App`); `main.tsx` monta o `App`.
- **Segurança:** a empresa vem do `EmpresaAtual`; nenhum endpoint aceita empresa do cliente HTTP. Sem autenticação, como o resto do painel na demo.
- **Performance:** a lista faz 1 consulta de página, 1 de contagem, 1 de carrinhos em lote, 1 de variantes em lote e 1 de clientes em lote, para 10 pedidos.
- **Documentação:** `GLOSSARY.md` (já atualizado) vai no PR do primeiro ticket; CLAUDE.md (estrutura do `pedido`, `carrinho`, `conversa`, front e contrato SSE) é atualizado pelos tickets que mudam cada parte.

## Perguntas em aberto
