# Correções do Kanban de Atendimentos
Status: aprovada (2026-12-16)

Spec anterior: `docs/specs/2026-12-15-painel-kanban-atendimentos.md` (aprovada, não alterada). Esta spec **substitui** as regras RN02, RN06 e RN14 de lá nos pontos indicados abaixo; o resto continua valendo.

## Problema e objetivo
No teste manual da tela de Atendimentos (depois da #93) apareceram seis problemas:
- o visual não segue o protótipo do Doop: as colunas se fundem com o fundo;
- `AGUARDANDO_HUMANO` mostra o chamado mais antigo no topo;
- abrir uma conversa leva ≈ 2,4 s;
- o quadro muda de largura quando o painel lateral aparece;
- falta hover;
- "Assumir atendimento" leva ≈ 3 s.

**Causa medida da lentidão.** Cada consulta ao Supabase (`us-east-2`) custa ≈ 180 ms de ida e volta.
- **Abrir conversa.** O detalhe faz 6 consultas em série e só depois busca o pedido ou o carrinho.
- **Assumir.** O POST faz 5 consultas. Depois, o SSE `CONVERSA_ASSUMIDA` e o 204 disparam **cada um** uma recarga completa (quadro, detalhe, pedido/carrinho): 7 requisições, duplicadas e disputando o pool de 5 conexões.

**Objetivo.** A tela segue o protótipo, tem largura fixa e hover. Abrir uma conversa e assumir respondem na hora: o painel abre com os dados do card e o card muda de coluna no clique. Só sai da rede o que mudou.

## Fora do escopo
- Mudar a região do Supabase. Infraestrutura do humano; cortaria cada ida e volta para ≈ 20 ms.
- Itens do protótipo que são funcionalidade nova:
  - "Fila de hoje" e seus filtros (Todos/Comigo/Com pedido);
  - busca e botão Filtrar no cabeçalho;
  - linha de carrinho no card;
  - botões "Aplicar desconto" e "Editar itens";
  - card do bot e do atendente na sidebar.
- Otimizar o `GET /api/conversas` além da empresa guardada (RN06): as 4 consultas restantes ficam.
- Envio SSE assíncrono, heartbeat e várias instâncias (continua na #65).
- Layout abaixo de 1280 px.

## Fluxos

### Abrir uma conversa
```mermaid
flowchart TD
    A[Clique no card] --> B[Painel mostra na hora nome, telefone e estado do card]
    B --> C{Card tem pedidoId?}
    C -- sim --> D[GET /api/pedidos/pedidoId]
    C -- não --> E[GET /api/carrinhos?clienteId=]
    B --> F[GET /api/conversas/id enxuto: chamado]
    D & E & F --> G[Seções do painel preenchidas conforme chegam]
    F -- 404 --> H[Painel volta ao estado vazio e o quadro recarrega]
    D -- falha --> I[Mensagem de falha de carga; dados do card continuam]
    E -- falha --> I
    F -- falha --> I
```

### Assumir
```mermaid
flowchart TD
    A[Clique em Assumir] --> B[Card vai para HUMANO e painel mostra HUMANO na hora]
    B --> C[POST /api/conversas/id/assumir]
    C -- 204 --> D[Nada mais: o SSE CONVERSA_ASSUMIDA recarrega só o quadro]
    C -- 409 --> E[Desfaz a mudança local, mostra o erro do corpo e recarrega o quadro]
    C -- 404 --> F[Desfaz, painel volta ao estado vazio e recarrega o quadro]
    C -- rede ou 5xx --> G[Desfaz e mostra a mensagem genérica]
```

### Evento SSE
```mermaid
flowchart TD
    A[Evento SSE] --> B[Pede recarga do quadro]
    B --> C{Recarga do quadro em andamento?}
    C -- sim --> D[Marca uma recarga pendente: no máximo uma roda depois]
    C -- não --> E[GET /api/conversas]
    A --> F{clienteId do evento = cliente da conversa aberta<br/>e tipo diferente de CONVERSA_ASSUMIDA?}
    F -- sim --> G[Recarrega chamado e pedido/carrinho do painel]
    F -- não --> H[Painel não busca nada]
    R[Conexão reaberta depois de queda] --> B
    R --> G
```

## Design estrutural
Muda a interface pública: o corpo do `GET /api/conversas/{id}` e o `ConversaDetalhe`.

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class EmpresaAtual {
        +id() UUID  "resolve uma vez e guarda"
    }
    class ConversaService {
        +quadro(empresaId, desde) Quadro  "ordem única: última mensagem desc"
        +detalhe(empresaId, conversaId) Optional~ConversaDetalhe~  "2 consultas"
        +assumir(empresaId, conversaId)  "2 consultas no caminho feliz"
    }
    class ConversaDetalhe {
        <<record>>
        conversaId
        estado
        pedidoId
        motivos
        chamadoCriadoEm
    }
    ConversaService --> ConversaDetalhe
```

### Sequência do fluxo principal (assumir)
```mermaid
sequenceDiagram
    participant Tela
    participant API as ConversaController
    participant S as ConversaService
    participant BD as Postgres
    Tela->>Tela: card para HUMANO (otimista)
    Tela->>API: POST /assumir
    API->>S: assumir(empresaId, id)
    S->>BD: UPDATE conversa ... WHERE estado=AGUARDANDO_HUMANO RETURNING cliente_id
    S->>BD: UPDATE chamado ABERTO -> ATENDIDO RETURNING id
    S-->>API: ok (evento depois do commit)
    API-->>Tela: 204
    API--)Tela: SSE CONVERSA_ASSUMIDA
    Tela->>API: GET /api/conversas (uma vez)
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `EmpresaAtual` | Devolve a empresa da requisição de gestão, consultando o banco só na primeira vez que der certo | empresa | existente |
| `ConversaService` | Quadro com uma ordem só, detalhe enxuto, assumir com menos consultas | conversa | existente |
| `ConversaRepository` / `ChamadoRepository` | `UPDATE ... RETURNING` do assumir e chamado mais recente da conversa | conversa | existente |
| `ConversaDetalhe` | Só os dados que o card não tem (chamado) | conversa (API) | existente, alterado |
| `useQuadro` | Recarga única: pedido durante uma carga vira no máximo uma carga depois; aplica mudança otimista | front | existente |
| `useDetalhe` | Chamado e pedido/carrinho em paralelo, decididos pelo card | front | existente |
| `useAssumir` | Otimista com desfazer; 204 não recarrega nada | front | existente |
| `useEventosPainel` | Passa o tipo e o `clienteId` do evento para a tela decidir o que recarregar | front | existente |
| `PainelLateral` | Sempre visível (380 px): estado vazio, fechar, rodapé fixo com Assumir | front | existente |

### Patterns
Nenhum: solução simples atende.

### Dependências novas
Nenhuma.

### Reuso
- Endpoints `GET /api/pedidos/{id}` e `GET /api/carrinhos` sem mudança.
- `KanbanCard`, `PanelHeader`, `Button`, `NavItem`, tokens do `tokens.css` (hover com `color-mix` sobre tokens, como o card selecionado já faz).

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D1 | Ordem das colunas | fila (mais antigo primeiro) em `AGUARDANDO_HUMANO`; mais recente primeiro em todas | mais recente primeiro em todas, pela última mensagem | pedido do humano no teste; um critério só, igual ao "há N min" do card | sim |
| D2 | Origem dos dados do topo do painel | buscar no detalhe; usar o card do quadro | card do quadro | já está na tela; abre na hora | sim |
| D3 | Chamado do painel | detalhe enxuto no endpoint existente; endpoint novo `/chamado` | detalhe enxuto no `GET /api/conversas/{id}` | reaproveita contrato e teste de isolamento; cai de 6 para 2 consultas | sim |
| D4 | Seção "Última mensagem do cliente" do painel | manter; remover | remover | o humano pediu que o clique busque só chamado e pedido/carrinho; o card já mostra a última mensagem | sim |
| D5 | Assumir na tela | esperar o 204; otimista com desfazer | otimista com desfazer | a resposta vem em ≈ 0,5 s; a tela não espera | sim |
| D6 | Quem recarrega depois do assumir | o 204; o SSE | o SSE, só o quadro; recargas que chegam durante uma carga viram uma | elimina a duplicação; o painel não muda com o assumir (pedido e carrinho iguais) | sim |
| D7 | Empresa da requisição | consultar sempre; guardar | guardar depois da primeira consulta que der certo | o número do simulador é fixo na demo; o login vai substituir o `EmpresaAtual` | sim |
| D8 | Painel lateral | aparece só com seleção; sempre visível | sempre visível, 380 px, estado vazio e botão fechar | o quadro não muda de largura; igual ao protótipo | sim |

## Regras de negócio
- **RN01 – Ordem (substitui a RN02 da spec anterior).** As três colunas ordenam pela última mensagem da conversa, de qualquer autor, da mais recente para a mais antiga. Conversa sem mensagem vai para o fim.
- **RN02 – Detalhe enxuto (substitui o corpo da RN06 anterior).** `GET /api/conversas/{id}` devolve `conversaId`, `estado`, `pedidoId` (RN05 anterior), `motivos` e `chamadoCriadoEm`. Os dois últimos vêm do chamado `ABERTO` ou do `ATENDIDO` mais recente; sem chamado, motivos vazios e data nula. São no máximo 2 consultas: a conversa (empresa e id) e o chamado mais recente. Isolamento, 404 e 400 sem mudança.
- **RN03 – Painel.**
  - Sempre visível, com 380 px de largura, e o quadro nunca muda de largura.
  - **Sem seleção:** "Selecione um atendimento para ver os detalhes".
  - **Com seleção:**
    - o topo (nome, telefone, estado) vem do card no quadro atual e aparece na hora;
    - o chamado e o pedido (se o card tem `pedidoId`) ou o carrinho são buscados em paralelo, nunca pedido e carrinho juntos;
    - cada seção mostra "Carregando…" até a sua resposta chegar.
  - O botão fechar (×) volta ao estado vazio.
  - O botão Assumir fica fixo no rodapé do painel e só aparece em `AGUARDANDO_HUMANO`.
  - Se a conversa selecionada some do quadro recarregado, o painel volta ao estado vazio.
- **RN04 – Assumir na tela (substitui a parte de assumir da RN14 anterior).**
  - **No clique:** o card passa para o topo de `HUMANO` e o painel mostra `HUMANO`, sem esperar o servidor.
  - **204:** nada mais é buscado pela tela por causa do 204.
  - **409:** desfaz, mostra o `erro` do corpo (ou a mensagem genérica, sem corpo) e recarrega o quadro.
  - **404:** desfaz, volta o painel ao estado vazio e recarrega o quadro.
  - **Qualquer outra falha:** desfaz e mostra a mensagem genérica.
  - Um POST em andamento bloqueia outro clique.
- **RN05 – Recarga por evento (substitui a parte de eventos da RN14 anterior).**
  - Todo evento SSE pede a recarga do quadro.
  - Pedido que chega com uma carga do quadro em andamento vira **uma** carga depois dela, mesmo que cheguem vários.
  - O painel recarrega (chamado e pedido/carrinho) só quando o `clienteId` do evento é o da conversa aberta e o tipo não é `CONVERSA_ASSUMIDA`.
  - A reabertura da conexão depois de queda recarrega o quadro e o painel aberto.
- **RN06 – Empresa guardada.** `EmpresaAtual.id()` consulta o banco só até a primeira resposta válida e depois devolve o id guardado. Se o número não está cadastrado, lança `NumeroNaoCadastradoException` e não guarda nada: a próxima chamada consulta de novo.
- **RN07 – Assumir no backend (mesma regra da RN07 anterior, menos consultas).**
  - **Caminho feliz:** 2 comandos.
    - `UPDATE` condicional da conversa (`empresa`, `id`, `estado = AGUARDANDO_HUMANO`) com `RETURNING` do `cliente_id`.
    - `UPDATE` do chamado `ABERTO` da conversa para `ATENDIDO` com `RETURNING` do id.
  - **Se o primeiro `UPDATE` não afeta linha,** uma consulta decide entre 404 (não existe na empresa) e 409.
  - Evento, transação, códigos e mensagens sem mudança.
- **RN08 – Visual (complementa a RN15 anterior).**
  - A área principal tem fundo `--color-surface`.
  - As colunas são blocos `--color-sunken` separados, como no frame `E9toIgSaoG`.
  - O painel tem borda à esquerda.
- **RN09 – Hover.**
  - Card do Kanban, item do menu lateral, botão Assumir e botão fechar mudam de aparência sob o mouse, usando só tokens (ou `color-mix` de tokens).
  - O card selecionado mantém a cor de seleção.

## Critérios de aceite (testáveis)
- CA01: Dado conversas em `AGUARDANDO_HUMANO` com mensagens em horários diferentes, quando o quadro é pedido, então a de mensagem mais recente vem primeiro (o mesmo vale para `HUMANO` e `BOT`, e sem mensagem vai para o fim).
- CA02: Dado uma conversa com chamado, quando `GET /api/conversas/{id}`, então o corpo tem só `conversaId`, `estado`, `pedidoId`, `motivos` e `chamadoCriadoEm`; sem chamado, motivos vazios e data nula; de outra empresa, 404.
- CA03: Dado nenhuma conversa selecionada, quando a tela carrega, então o painel mostra o estado vazio e o quadro tem a mesma largura de quando há conversa selecionada.
- CA04: Dado um card com `pedidoId`, quando clicado, então nome, telefone e estado aparecem antes de qualquer resposta, e saem só `GET /api/conversas/{id}` e `GET /api/pedidos/{pedidoId}`, ao mesmo tempo, sem `GET /api/carrinhos`; sem `pedidoId`, sai `GET /api/carrinhos?clienteId=` no lugar do pedido.
- CA05: Dado o painel aberto, quando clica em fechar, então volta ao estado vazio.
- CA06: Dado uma conversa `AGUARDANDO_HUMANO` aberta, quando clica em Assumir, então o card aparece em `HUMANO` antes do 204, e depois do 204 a tela não faz nenhuma requisição por causa dele.
- CA07: Dado o assumir com 409, então a tela desfaz a mudança, mostra o erro e recarrega o quadro; com 404, desfaz, fecha o painel e recarrega; com outra falha, desfaz e mostra a mensagem genérica.
- CA08: Dado uma carga do quadro em andamento, quando chegam vários eventos, então sai exatamente mais uma carga depois dela.
- CA09: Dado o painel aberto, quando chega evento de outro cliente ou `CONVERSA_ASSUMIDA` do mesmo cliente, então o painel não busca nada; quando chega `NOVA_MENSAGEM` do mesmo cliente, o painel recarrega.
- CA10: Dado `EmpresaAtual`, quando `id()` é chamado duas vezes, então o banco é consultado uma vez; se a primeira falha com número não cadastrado, a segunda consulta de novo.
- CA11: Dado o assumir de uma conversa `AGUARDANDO_HUMANO`, então a conversa vira `HUMANO`, o chamado vira `ATENDIDO` e o evento sai como antes; de outra empresa, 404; já `HUMANO`, 409, sem mudança e sem evento.
- CA12: Dado um card, um item do menu ou um botão, quando o mouse passa por cima, então o estilo de hover se aplica (regra CSS `:hover` presente no CSS Module, só com tokens).

## Matriz de testes
| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA01, RN01 | `AGUARDANDO_HUMANO` ordenada pela mensagem mais recente (não mais pelo chamado mais antigo) | decisão | 2 conversas com chamado antigo + mensagem nova e chamado novo + mensagem antiga → a de mensagem nova primeiro | unit (`ConversaService`) |
| T02 | CA01, RN01 | conversa sem mensagem | partição | uma com mensagem, uma sem → a sem por último | unit |
| T03 | CA02, RN02 | corpo do detalhe enxuto com chamado | partição | conversa com chamado aberto → só os 5 campos | integração (`ConversaController`) |
| T04 | CA02, RN02 | detalhe sem chamado | partição | conversa sem chamado → motivos vazios, data nula, `pedidoId` nulo | unit |
| T05 | CA02, RN02 | detalhe de outra empresa | erro | id de outra empresa → 404 | integração |
| T06 | CA10, RN06 | segunda chamada usa o guardado | estado | 2 chamadas → 1 consulta | unit (`EmpresaAtual`) |
| T07 | CA10, RN06 | falha não é guardada | erro | 1ª lança `NumeroNaoCadastradoException`, 2ª consulta de novo | unit |
| T08 | CA11, RN07 | assumir feliz com `UPDATE ... RETURNING` | estado | `AGUARDANDO_HUMANO` + chamado aberto → `HUMANO`, `ATENDIDO`, evento com `chamadoId` | integração (Postgres) |
| T09 | CA11, RN07 | assumir sem chamado aberto | partição | `AGUARDANDO_HUMANO` sem chamado aberto → `HUMANO`, evento com `chamadoId` nulo | integração |
| T10 | CA11, RN07 | `UPDATE` sem linha e conversa existe | erro | conversa `HUMANO` → 409, sem evento | integração |
| T11 | CA11, RN07 | `UPDATE` sem linha e conversa não existe na empresa | erro | id de outra empresa → 404 | integração |
| T12 | CA03, RN03 | estado vazio do painel | partição | sem seleção → texto do estado vazio, painel presente | unit (front, `AtendimentosPage`) |
| T13 | CA04, RN03 | clique em card com `pedidoId` | decisão | topo do card antes das respostas; só detalhe + pedido, em paralelo | unit (front) |
| T14 | CA04, RN03 | clique em card sem `pedidoId` | decisão | só detalhe + carrinho | unit (front) |
| T15 | RN03 | resposta do detalhe 404 | erro | 404 → painel vazio e quadro recarrega | unit (front) |
| T16 | RN03 | falha do complemento | erro | pedido 500 → mensagem de falha; topo do card continua | unit (front) |
| T17 | RN03 | conversa selecionada some do quadro recarregado | estado | quadro sem o card → painel vazio | unit (front) |
| T18 | CA05, RN03 | fechar | estado | clique no × → estado vazio | unit (front) |
| T19 | CA06, RN04 | assumir otimista e 204 sem recarga | estado | card em `HUMANO` antes do 204; nenhuma requisição depois do 204 | unit (front) |
| T20 | CA07, RN04 | assumir 409 | erro | desfaz, erro do corpo, recarrega quadro | unit (front) |
| T21 | CA07, RN04 | assumir 404 | erro | desfaz, painel vazio, recarrega quadro | unit (front) |
| T22 | CA07, RN04 | assumir falha de rede | erro | desfaz e mensagem genérica, sem recarga | unit (front) |
| T23 | CA08, RN05 | recarga única com carga em andamento | estado | 3 pedidos durante uma carga → exatamente 1 carga depois | unit (front, `useQuadro`) |
| T24 | CA09, RN05 | evento de outro cliente | decisão | `NOVA_MENSAGEM` de outro `clienteId` → painel não busca | unit (front) |
| T25 | CA09, RN05 | `CONVERSA_ASSUMIDA` do mesmo cliente | decisão | → painel não busca, quadro recarrega | unit (front) |
| T26 | CA09, RN05 | `NOVA_MENSAGEM` do mesmo cliente | decisão | → painel recarrega chamado e complemento | unit (front) |
| T27 | RN05 | reconexão | estado | `error` seguido de `open` → quadro e painel recarregam | unit (front) |
| T28 | CA12, RN09 | hover só com tokens | partição | CSS Modules do card, NavItem e Button têm `:hover` sem cor literal (varredura do `tokens.test.ts` cobre) | unit (front) |

## Casos de borda e erros
- **Dois cliques no Assumir:** o segundo é ignorado enquanto o POST está em andamento (RN04).
- **Outro atendente assumiu antes:** 409, a tela desfaz e o quadro recarregado mostra a coluna certa.
- **Evento chega antes do 204:** o quadro recarrega com o estado do servidor, que já é `HUMANO`, igual ao otimista. O 204 depois não faz nada.
- **Resposta atrasada de uma conversa que não está mais selecionada:** descartada (regra da #93, mantida).
- **Conversa assumida some do quadro:** não acontece, porque `HUMANO` sempre aparece. Uma conversa `BOT` com mais de 24h some e o painel volta ao estado vazio (RN03).
- **Número do simulador desativado depois de guardado:** a empresa guardada continua valendo até reiniciar a aplicação. Aceito na demo; o login substitui.

## Impacto
- **Banco:** nenhuma migration. Duas consultas novas com `UPDATE ... RETURNING` no `conversa`.
- **API pública:** o corpo de `GET /api/conversas/{id}` perde `clienteId`, nome, telefone, `ultimaMensagem` e `ultimaMensagemDoCliente`; a seção "Última mensagem do cliente" sai do painel (D4). Os testes que verificam esses campos e a ordem antiga de `AGUARDANDO_HUMANO` mudam **por decisão desta spec** (regra nova, não enfraquecimento): o humano aprova isso ao aprovar a spec.
- **Performance:**
  - abrir conversa: de ≈ 2,4 s até o painel para o topo na hora e o resto em ≈ 1 s;
  - assumir: de 7 requisições (≈ 3 s) para 2, com a tela respondendo no clique;
  - todo endpoint de gestão: uma consulta a menos (empresa guardada).
- **Documentação:** CLAUDE.md, "Estrutura da demo" (`conversa`: detalhe e ordem; `empresa`: `EmpresaAtual` guarda o id) e "Painel do atendente" (painel fixo, recarga única, assumir otimista; atualizar "O que ainda não existe").

## Perguntas em aberto
