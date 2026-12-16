# Painel do atendente: kanban de atendimentos
Status: aprovada (2026-12-15)
Revisão aprovada pelo humano (2026-12-15, antes de qualquer worker): sem módulo `painel`; cada endpoint fica no módulo dono do dado (D09, D11) e o front compõe carrinho e pedido.
Revisão aprovada pelo humano (2026-12-15, no PR #95): `typescript` 6.0.3 em vez de 7.0.2, porque o peer do `typescript-eslint@8.76.0` exige `<6.1.0`.
Revisão aprovada pelo humano (2026-12-15, durante a #89): o card não mostra o carrinho; o carrinho de um cliente só é buscado ao clicar na conversa e aparece no painel lateral (RN04, RN04a, RN14, D11). Evita a URL com os ids de todos os clientes do quadro.
Revisão aprovada pelo humano (2026-12-15, no PR #97): o card mostra só a conversa (sem pedido); ao clicar, o painel lateral mostra o pedido da conversa, ou, se ela não tem pedido, o carrinho do cliente (vazio aparece como vazio). O pedido é buscado um por vez, em `GET /api/pedidos/{id}`, no lugar do lote (RN04, RN04b, RN06, RN13, RN14, D11). O pedido completo fica para a tela de Pedidos.

## Problema e objetivo
Hoje o chamado é aberto e o atendente é avisado por SSE, mas não há tela: ninguém da loja vê as conversas, o carrinho ou o pedido do cliente, e nada tira a conversa de `AGUARDANDO_HUMANO`. Esta feature cria a primeira tela do **painel do atendente** (React), seguindo o protótipo do Doop (`E9toIgSaoG`, canvas `LbzmZ7XI1L`): um kanban com as conversas por estado (`AGUARDANDO_HUMANO`, `HUMANO`, `BOT`), um painel lateral com o chamado, o carrinho e o pedido, e a ação **assumir**. O bot fica calado enquanto um atendente cuida da conversa, e o pedido ganha um número sequencial por empresa.

Vocabulário: ver `GLOSSARY.md` (Conversa, Chamado, Assumir, Painel do atendente, Pedido, Atendente). Decisão do front: `docs/adr/0007-painel-em-react-no-mesmo-repositorio.md`.

## Fora do escopo
- Responder ao cliente pelo sistema: em `HUMANO` o atendente responde fora dele (na produção, app WhatsApp Business em *coexistence*; na demo, nada).
- "Devolver ao bot" e "Encerrar" (`HUMANO → BOT`, `→ ENCERRADA`): a conversa fica em `HUMANO` até a próxima feature (ou o `/reset` da demo).
- Assumir uma conversa em `BOT` sem chamado.
- "Aplicar desconto", "Editar itens", validar/cobrar o pedido (transições além de `AGUARDANDO_VALIDACAO`).
- Busca, filtros ("Todos", "Comigo", "Com pedido"), login, identidade do atendente e quem assumiu.
- Outras telas (Pedidos, Clientes, Produtos, Configurações) e itens de menu para elas; card "Bot ativo"; card do atendente logado.
- Motivo livre do chamado (resumo pela IA).
- Layout para telas < 1280 px.
- Empacotar o build do front no jar (`frontend-maven-plugin`) e o deploy.
- TypeScript no Quality Gate do Sonar (configuração do Sonar é do humano).
- E2E com navegador.

## Fluxos

### Carregar e manter o quadro (front)
```mermaid
flowchart TD
    A[Abrir /atendimentos] --> B[GET /api/conversas]
    B -- 200 --> C[Renderiza 3 colunas<br/>coluna vazia mostra texto]
    B -- erro --> E[Mensagem de erro na tela<br/>quadro anterior mantido]
    A --> S[EventSource /api/conversas/eventos]
    S -- evento qualquer --> B
    S -- detalhe aberto e evento --> D[GET /api/conversas/id]
    S -- conexão cai --> R[EventSource reconecta sozinho]
    R -- reabriu --> B
    T[Timer de 1 min] --> H[Recalcula 'há X min']
    C -- clique num card --> D
    D -- 200 --> D1{Conversa tem pedidoId?}
    D1 -- sim --> D2[GET /api/pedidos/pedidoId]
    D1 -- não --> D3[GET /api/carrinhos?clienteId=id do cliente]
    D2 -- 200 --> P[Painel lateral com o pedido]
    D3 -- 200 --> P2[Painel lateral com o carrinho<br/>vazio mostra Carrinho vazio]
    D2 -- erro --> E
    D3 -- erro --> E
    D -- 404 --> F[Fecha o painel e recarrega o quadro]
```

### Assumir atendimento
```mermaid
flowchart TD
    A[Atendente clica Assumir atendimento<br/>botão só em AGUARDANDO_HUMANO] --> B[POST /api/conversas/id/assumir]
    B --> C{Conversa da empresa existe?}
    C -- não --> N[404 corpo erro]
    C -- sim --> D{UPDATE condicional:<br/>estado = AGUARDANDO_HUMANO?}
    D -- 0 linhas --> X[409 Esta conversa não está aguardando atendente]
    D -- 1 linha --> E[conversa HUMANO<br/>chamado ABERTO vira ATENDIDO<br/>mesma transação]
    E --> F[Publica CONVERSA_ASSUMIDA]
    F --> G[204]
    G --> H[Depois do commit: SSE aos inscritos da empresa]
    X --> M[Front mostra a mensagem e recarrega quadro e detalhe]
    N --> M2[Front fecha o painel e recarrega o quadro]
```

### Mensagem do cliente por estado (AtendimentoService)
```mermaid
flowchart TD
    A[processarMensagem] --> B[Grava a mensagem do cliente<br/>publica NOVA_MENSAGEM em qualquer estado]
    B --> C{Estado da conversa}
    C -- BOT --> D[Agente responde<br/>resposta gravada como BOT]
    D -- fallback --> FT[chamarAtendente FALHA_TECNICA]
    C -- AGUARDANDO_HUMANO --> F[Resposta fixa MENSAGEM_AGUARDANDO_ATENDENTE<br/>gravada como BOT]
    C -- HUMANO --> G[Bot calado: não chama o agente,<br/>não grava resposta, texto nulo]
```

### chamarAtendente (alterado)
```mermaid
flowchart TD
    A[chamarAtendente] --> B{Conversa em HUMANO?}
    B -- sim --> Z[Nada muda: sem chamado, sem evento]
    B -- não --> C[Fluxo atual RN07 da spec 2026-12-10:<br/>AGUARDANDO_HUMANO, abre ou atualiza chamado]
```

### Número do pedido
```mermaid
flowchart TD
    A[PedidoService.finalizar com pedido completo] --> B[UPDATE contador da empresa<br/>ultimo = ultimo + 1 RETURNING]
    B --> C[Grava o pedido com o número]
    C -- falha depois --> R[Rollback: o número se perde, buraco aceito]
    C --> D[PedidoFinalizado como hoje]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class EmpresaAtual {
        +id() UUID
    }
    class ConversaController {
        +quadro() QuadroResponse
        +detalhe(conversaId) ConversaDetalheResponse
        +assumir(conversaId) 204
        +eventos() SseEmitter
        +chamados() List~ChamadoResumo~
    }
    class CanalAtendimento {
        movida de simulador para conversa
    }
    class ConversaService {
        +quadro(empresaId, desde) Quadro
        +detalhe(empresaId, conversaId) Optional~ConversaDetalhe~
        +assumir(empresaId, conversaId)
        ~chamarAtendente: sem efeito em HUMANO
        ~registrarMensagemDoCliente: NOVA_MENSAGEM em todo estado
    }
    class ClienteService {
        +resumos(empresaId, ids) Map~UUID, ClienteResumo~
    }
    class CarrinhoController {
        +doCliente(clienteId) CarrinhoDoClienteResponse
    }
    class CarrinhoService {
        +ver(empresaId, clienteId) CarrinhoResumo
    }
    class PedidoController {
        +porId(id) PedidoResumo
    }
    class PedidoService {
        +resumo(empresaId, id) Optional~PedidoResumo~
        ~finalizar: grava numero
    }
    ConversaController --> EmpresaAtual
    ConversaController --> ConversaService
    ConversaController --> CanalAtendimento
    ConversaService --> ClienteService
    CarrinhoController --> EmpresaAtual
    CarrinhoController --> CarrinhoService
    PedidoController --> EmpresaAtual
    PedidoController --> PedidoService
```

Front (`frontend/src`), espelhando os componentes do Doop:
```mermaid
classDiagram
    class AtendimentosPage
    class useQuadro { +quadro +erro +recarregar() }
    class useEventosPainel { +onEvento(callback) }
    class api { +buscarConversas() +buscarConversa(id) +buscarCarrinho(clienteId) +buscarPedido(id) +assumir(id) }
    class Sidebar
    class NavItem
    class PageHeader
    class KanbanColumn
    class KanbanCard
    class PainelLateral
    class Avatar
    class Badge
    class Button
    AtendimentosPage --> useQuadro
    AtendimentosPage --> useEventosPainel
    AtendimentosPage --> KanbanColumn
    AtendimentosPage --> PainelLateral
    KanbanColumn --> KanbanCard
    KanbanCard --> Avatar
    KanbanCard --> Badge
    PainelLateral --> Button
    useQuadro --> api
```

### Sequência do fluxo principal
```mermaid
sequenceDiagram
    participant UI as AtendimentosPage
    participant C as ConversaController
    participant CS as ConversaService
    participant CL as ClienteService
    participant CC as CarrinhoController
    participant PC as PedidoController
    participant SSE as CanalAtendimento
    UI->>C: GET /api/conversas
    C->>CS: quadro(empresaId, agora - 24h)
    CS->>CL: resumos(empresaId, clienteIds)
    CS-->>C: 3 colunas ordenadas (nome de exibição, última mensagem, clienteId, pedidoId)
    C-->>UI: 200
    UI->>C: clique no card: GET /api/conversas/{id}
    C-->>UI: 200 (detalhe)
    alt conversa com pedidoId
        UI->>PC: GET /api/pedidos/{pedidoId}
        PC-->>UI: 200 (número, status, formas)
    else sem pedido
        UI->>CC: GET /api/carrinhos?clienteId={clienteId}
        CC-->>UI: 200 (itens, quantidade, total do cliente; vazio se não houver)
    end
    UI->>C: POST /api/conversas/{id}/assumir
    C->>CS: assumir(empresaId, id)
    CS-->>C: ok (CONVERSA_ASSUMIDA publicado)
    C-->>UI: 204
    SSE-->>UI: evento CONVERSA_ASSUMIDA (depois do commit)
    UI->>C: GET /api/conversas
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `empresa/EmpresaAtual` | Diz a empresa da requisição HTTP de gestão; nesta fatia, a do número `simulador.phone-number-id` (via `NumeroWhatsappService`). O login vai substituí-la. | aplicação | nova |
| `conversa/ConversaController` | `/api/conversas` (quadro, detalhe, assumir, eventos) e `/api/chamados`; mapeia as exceções para 400/404/409 com `{"erro"}`. | web | nova |
| `conversa/CanalAtendimento` | SSE por empresa (comportamento atual), agora ouvindo também `CONVERSA_ASSUMIDA`. | web | movida de `simulador` |
| `conversa/*Response` | Records do contrato JSON do quadro e do detalhe. | web | novas |
| `conversa/ConversaService` | Ganha `quadro` (colunas, filtro de 24h, ordem, nome de exibição pelos `resumos` do `ClienteService`), `detalhe` e `assumir`; `chamarAtendente` ignora `HUMANO`; `NOVA_MENSAGEM` em todo estado. | domínio (API) | alterada |
| `conversa/Quadro`, `ConversaNoQuadro`, `ConversaDetalhe`, `UltimaMensagem` | Visões públicas da conversa (sem entidade). | domínio (API) | novas |
| `carrinho/CarrinhoController` | `GET /api/carrinhos?clienteId=<id>`: o carrinho `ABERTO` de um cliente, na empresa atual (usa `CarrinhoService.ver`). | web | nova |
| `pedido/PedidoController` | `GET /api/pedidos/{id}`: o pedido, se é da empresa atual; senão 404. | web | nova |
| `conversa/ConversaNaoEncontradaException`, `ConversaNaoAguardaAtendenteException` | Recusas do assumir; implementam `ErroDeNegocio`. | domínio (API) | novas |
| `conversa/AutorMensagem` | Passa a ser `public` (vai na `UltimaMensagem`). | domínio (API) | alterada |
| `conversa/TipoEventoAtendimento` | Ganha `CONVERSA_ASSUMIDA`. | domínio (API) | alterada |
| `cliente/ClienteService`, `ClienteResumo` | `resumos(empresaId, ids)` em lote; o resumo ganha `nome` e `nomePerfil`. | domínio (API) | alterada |
| `carrinho/CarrinhoService` | `ver` passa a receber `empresaId` (RN16 da spec anterior) e é o que o controller usa; sem método em lote. | domínio (API) | alterada |
| `pedido/PedidoService`, `PedidoResumo` | `resumo(empresaId, id)` de um pedido; o resumo ganha `numero`; `finalizar` grava o número. | domínio (API) | alterada |
| `atendimento/AtendimentoService` | Em `HUMANO`, não chama o agente nem grava resposta. | aplicação | alterada |
| `simulador/SimuladorController` e `index.html` | Perdem os endpoints `/atendimento/*`; a página ignora resposta com texto nulo. | web | alterada |
| `frontend/` (Vite + React + TS) | Página Atendimentos, componentes do protótipo, `tokens.css`, cliente da API e do SSE; o card usa só a conversa; no detalhe, junta a conversa com o pedido ou, sem pedido, com o carrinho do cliente. | front | nova |

### Patterns
Nenhum: solução simples atende. Cada controller chama só o serviço do seu módulo; o `ConversaService` usa a API pública do `ClienteService` para o nome; o front escolhe no detalhe, pelo `pedidoId`, entre o pedido e o carrinho do cliente (`clienteId`); o assumir é um `UPDATE` condicional (o mesmo jeito de garantir atomicidade usado em `baixarEstoque`).

### Dependências novas
Nenhuma no `pom.xml`. No `frontend/package.json`, todas com versão fixa e `package-lock.json` commitado, validadas pela regra npm (RN17) no ticket que as instala. Versões consultadas no registro em 2026-12-15; se a resolução de peer dependencies exigir outra versão do **mesmo** pacote, o worker usa a compatível e registra no PR.

| Pacote (nome exato) | Versão | Para que serve aqui | Existe no registro? | Publisher | Alternativa sem dependência |
|---|---|---|---|---|---|
| `react`, `react-dom` | 19.3.1 | UI (ADR 0007) | sim | Meta (facebook/react) | página estática (rejeitada no ADR 0007) |
| `typescript` | 6.0.3 | tipagem | sim | Microsoft | JS puro (rejeitado no grill) |
| `@types/react`, `@types/react-dom` | 19.3.4 / 19.3.0 | tipos do React | sim | DefinitelyTyped | nenhuma |
| `vite` | 8.4.4 | dev server com proxy e build | sim | vitejs | nenhuma razoável |
| `@vitejs/plugin-react` | 6.3.1 | JSX/Fast Refresh no Vite | sim | vitejs | nenhuma |
| `vitest`, `@vitest/coverage-v8` | 5.1.2 | testes e cobertura | sim | vitest-dev | nenhuma |
| `jsdom` | 31.3.0 | DOM nos testes | sim | jsdom | nenhuma |
| `@testing-library/react`, `@testing-library/user-event`, `@testing-library/jest-dom` | 16.3.3 / 14.6.15 / 8.0.0 | testar comportamento pela tela | sim | testing-library | asserções manuais no DOM |
| `eslint`, `@eslint/js`, `typescript-eslint`, `eslint-plugin-react-hooks`, `globals` | 10.17.0 / 10.0.1 / 8.76.0 / 7.1.1 / 17.15.0 | lint | sim | eslint / typescript-eslint / Meta / sindresorhus | sem lint |

### Reuso
- `CanalAtendimento` e seus testes (movidos), `EventoAtendimento`, `@TransactionalEventListener(AFTER_COMMIT)`.
- `ConversaService.chamadosAbertos` e `ChamadoResumo` (endpoint movido para `/api/chamados`).
- `NumeroWhatsappService.empresaDoNumero` + `simulador.phone-number-id` para a empresa (dentro do `EmpresaAtual`).
- Padrão de `UPDATE` condicional/atômico de `VarianteRepository.baixarEstoque`.
- Handlers `{"erro": ...}` do `SimuladorController` como modelo dos controllers novos.
- `TestcontainersConfiguration`, `BancoDeConversa`, `CatalogoTeste`, `CarrinhoTeste` nos testes.
- Tokens e componentes do Doop (`get_tokens` em CSS) como fonte do `tokens.css` e dos componentes React.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Tecnologia do painel | estática do Spring; Thymeleaf; React | React + TS + Vite em `frontend/` | ADR 0007 | caro |
| D02 | Padrão visual | lib de UI; Tailwind; tokens + componentes próprios | `tokens.css` (tokens do Doop) + componentes com os nomes do Doop + CSS Modules | o Doop é a fonte do design; código espelha os nomes | sim |
| D03 | Estado/dados no front | React Query/Redux/router; hooks + fetch + EventSource | hooks + `fetch` + `EventSource` nativos, sem router | uma tela só | sim |
| D04 | Como o atendente responde | coexistence; caixa de resposta no painel; fora do sistema | fora do sistema nesta fatia | sem tela de conversa (decisão do protótipo); canal vem com o webhook | sim |
| D05 | Cliente escreve em `HUMANO` | resposta fixa; nenhuma | nenhuma resposta automática | há uma pessoa conversando | sim |
| D06 | Efeito do assumir | só estado; estado + chamado | `AGUARDANDO_HUMANO → HUMANO` e chamado `ABERTO → ATENDIDO`, atômico por `UPDATE` condicional | o chamado deixa de estar "aberto" quando alguém o atende; dois cliques não assumem duas vezes | sim |
| D07 | Coluna `BOT` | todas; 24h; "hoje" | mensagem do cliente nas últimas 24h | janela de atendimento do WhatsApp | sim |
| D08 | Tempo real | eventos com payload completo; aviso + GET | SSE só avisa, a tela recarrega pelo `GET` | fonte da verdade única (RN11 da spec anterior) | sim |
| D09 | Onde fica a API | `simulador`; módulo `painel`; cada endpoint no módulo dono do dado | cada endpoint no módulo dono do dado: `conversa` (`/api/conversas`, `/api/chamados`, SSE com o `CanalAtendimento`), `carrinho` (`/api/carrinhos`), `pedido` (`/api/pedidos`); a empresa vem do `EmpresaAtual` (módulo `empresa`), ainda de `simulador.phone-number-id` até o login | decisão do humano na revisão: um módulo `painel` viraria agregador dependente de todos; o painel não é parte do simulador | sim |
| D10 | Número do pedido | 8 primeiros caracteres do UUID; sequencial por empresa | sequencial por empresa, contador próprio (`UPDATE ... RETURNING`), buracos aceitos, reset não zera | número falável; nunca aponta para dois pedidos | caro (migration) |
| D11 | Composição do quadro e do detalhe | consulta SQL única cruzando módulos; serviço agregador no backend; cada módulo devolve o seu dado e o front junta | `conversa` devolve as conversas com nome de exibição (usa `ClienteService.resumos`), `clienteId` e `pedidoId`; o card mostra só a conversa; no detalhe, o front busca o pedido (`GET /api/pedidos/{id}`) se houver `pedidoId`, senão o carrinho do cliente (revisões do humano: o card não mostra carrinho nem pedido) | cada módulo expõe só o próprio dado; o quadro é uma requisição só, sem N+1; `conversa` só ganha a dependência de `cliente` (e de `empresa`) | sim |
| D12 | Teste existente `deveRetornarBotSemEvento_quandoConversaEstaEmBot` | manter; substituir | substituído por `devePublicarNovaMensagemSemChamado_quandoConversaEstaEmBot` | o comportamento que ele protege mudou por decisão do humano (Q18 do grill) | sim |

## Regras de negócio
- **RN01 – Colunas do quadro.** O quadro mostra as conversas da empresa em três colunas: `AGUARDANDO_HUMANO` (todas), `HUMANO` (todas) e `BOT` (só com `ultima_mensagem_cliente_em` ≥ agora − 24h; o limite exato entra). `ENCERRADA` nunca aparece. Todas as colunas trazem todos os cards (sem corte).
- **RN02 – Ordem.** `AGUARDANDO_HUMANO`: chamado aberto mais antigo primeiro. `HUMANO` e `BOT`: última mensagem (de qualquer autor) mais recente primeiro.
- **RN03 – Nome de exibição.** `nome` do cliente; sem ele, `nome_perfil` do WhatsApp; sem os dois, o telefone.
- **RN04 – Card.** O `GET /api/conversas` traz, por conversa: `conversaId`, `estado`, `clienteId`, nome de exibição, telefone, última mensagem da conversa (texto, autor `CLIENTE`/`BOT`/`ATENDENTE`, data; nula se a conversa não tem mensagem) e `pedidoId` (RN05). O card mostra só a conversa: nem pedido nem carrinho (os dois só aparecem no painel lateral, RN06).
- **RN04a – Carrinho do cliente.** `GET /api/carrinhos?clienteId=<id>` (um cliente) devolve `clienteId`, quantidade de itens (soma das quantidades), total e itens (nome completo da variante, quantidade, preço unitário, subtotal). Cliente sem carrinho `ABERTO` na empresa atual (inclusive cliente de outra empresa) → 0 itens, total 0, itens vazios. `clienteId` ausente ou malformado → 400. O front só chama ao abrir o detalhe de conversa sem pedido.
- **RN04b – Pedido da conversa.** `GET /api/pedidos/{id}` devolve o pedido se ele é da empresa atual (`PedidoResumo`: id, número, status, forma de entrega, forma de pagamento); pedido inexistente ou de outra empresa → 404 com `{"erro": ...}` (sem revelar que existe). O front só chama ao abrir o detalhe de conversa com `pedidoId`.
- **RN05 – Pedido da conversa.** É o `pedidoId` do chamado mais recente da conversa, `ABERTO` ou `ATENDIDO`; sem chamado ou sem pedido, nulo.
- **RN06 – Detalhe.** O `GET /api/conversas/{conversaId}` traz tudo da conversa no card, mais: motivos do chamado (em ordem), data do chamado (`ABERTO` ou o mais recente `ATENDIDO`; nulo sem chamado) e a última mensagem **do cliente**. O painel lateral mostra também, se a conversa tem `pedidoId`, o pedido com número, status, forma de entrega e forma de pagamento (RN04b); senão, os itens do carrinho do cliente (RN04a), com "Carrinho vazio" quando não há itens. Nunca os dois.
- **RN07 – Assumir.** Só de `AGUARDANDO_HUMANO`. Numa transação: `UPDATE` condicional da conversa para `HUMANO` (`WHERE estado = 'AGUARDANDO_HUMANO'` e empresa), chamado `ABERTO` da conversa para `ATENDIDO`, publica `CONVERSA_ASSUMIDA` (com `chamadoId`). Conversa inexistente ou de outra empresa: `ConversaNaoEncontradaException` → 404. Existe mas o `UPDATE` não afetou linha (outro estado, ou outro clique venceu): `ConversaNaoAguardaAtendenteException` → 409 com "Esta conversa não está aguardando atendente". Em erro, nada muda e nenhum evento sai.
- **RN08 – `chamarAtendente` em `HUMANO`.** Não muda o estado, não abre nem atualiza chamado, não publica evento.
- **RN09 – Bot calado em `HUMANO`.** O `AtendimentoService` grava a mensagem do cliente, não chama o agente, não grava resposta e devolve `AgenteResponse(texto nulo, iterações vazias, fallback falso)`. A página do simulador não desenha bolha para texto nulo. `AGUARDANDO_HUMANO` continua com a resposta fixa.
- **RN10 – Eventos.** `NOVA_MENSAGEM` sai a cada mensagem do cliente, em qualquer estado (`chamadoId` nulo sem chamado aberto). `CONVERSA_ASSUMIDA` sai no assumir. Todos depois do commit, só aos inscritos da empresa, melhor esforço (RN11 da spec 2026-12-10, sem mudança).
- **RN11 – Número do pedido.** Sequencial por empresa, começa em 1, único na empresa (`UNIQUE (empresa_id, numero)`), gerado no `finalizar` por um contador por empresa incrementado atomicamente. Rollback depois de gerar deixa buraco (aceito). O reset da demo apaga pedidos mas não o contador. Na migration, os pedidos existentes recebem número por empresa, na ordem de `criado_em` (desempate por `id`), e o contador começa no maior.
- **RN12 – Isolamento por empresa.** A empresa de todo endpoint novo vem do `EmpresaAtual` (nesta fatia, `simulador.phone-number-id`; nunca do cliente HTTP). Toda leitura nova (`quadro`, `detalhe`, `resumos` de cliente, `resumo` de pedido, carrinho do cliente) e o `assumir` filtram por `empresaId`. `CarrinhoService.ver` passa a receber `empresaId` e devolve vazio para carrinho de outra empresa.
- **RN13 – Endpoints.** Módulo `conversa`: `GET /api/conversas` → `{aguardandoHumano: [], humano: [], bot: []}`; `GET /api/conversas/{conversaId}` → detalhe ou 404; `POST /api/conversas/{conversaId}/assumir` → 204, 404 ou 409; `GET /api/conversas/eventos` (`text/event-stream`); `GET /api/chamados` (o antigo `/api/simulador/atendimento/chamados`, mesmo corpo). Módulo `carrinho`: `GET /api/carrinhos?clienteId=<id>` (RN04a). Módulo `pedido`: `GET /api/pedidos/{id}` → pedido ou 404 (RN04b). Erros com corpo `{"erro": "..."}`. Id malformado (no caminho ou no parâmetro) → 400. Os endpoints `/api/simulador/atendimento/*` deixam de existir.
- **RN14 – Comportamento da tela.**
  - Qualquer evento SSE recarrega o quadro e, se houver detalhe aberto, o detalhe; ao reabrir a conexão depois de queda, recarrega o quadro.
  - Coluna vazia mostra "Nenhuma conversa aguardando" / "Nenhuma conversa com atendente" / "Nenhuma conversa com o bot nas últimas 24h".
  - O quadro carrega só `GET /api/conversas`; não chama `GET /api/pedidos` nem `GET /api/carrinhos`. O detalhe carrega `GET /api/conversas/{id}` e depois `GET /api/pedidos/{pedidoId}` se houver `pedidoId`, senão `GET /api/carrinhos?clienteId=` do cliente.
  - Falha em qualquer dessas chamadas mostra "Não foi possível carregar os atendimentos." e mantém o último quadro.
  - "Assumir atendimento" só aparece no detalhe em `AGUARDANDO_HUMANO`; em 409 mostra a mensagem do `erro` e recarrega; em 404 fecha o painel e recarrega.
  - Tempo relativo, recalculado a cada minuto: < 1 min "agora"; < 60 min "há N min"; < 24 h "há N h"; senão "há N d".
  - Motivos: `PEDIDO_FINALIZADO` "Pedido finalizado", `CLIENTE_PEDIU` "Cliente pediu atendente", `FALHA_TECNICA` "Falha técnica do bot".
  - Última mensagem do bot no card com prefixo "Bot: ".
  - Só desktop (≥ 1280 px). Sidebar só com "Atendimentos".
- **RN15 – Padrão visual.** Cores, fontes, tamanhos, raios e espaçamentos só por variáveis de `frontend/src/styles/tokens.css` (exportado dos tokens do Doop); nenhum hex fora dele. Cada componente do protótipo usado na tela vira um componente React com o nome do Doop e CSS Module próprio.
- **RN16 – Qualidade do front.** ESLint sem erro; testes Vitest + Testing Library; cobertura ≥ 80% de linha e branch no `frontend/src` (limite no `vitest.config`); job `frontend` no `ci.yml` com `npm ci`, lint, testes com cobertura e build. Dependabot passa a vigiar `npm` em `/frontend`.
- **RN17 – Dependências npm.** Antes de declarar um pacote: existe no registro com nome e versão exatos (`npm view <pacote>@<versão> version`); publisher conhecido, repositório vinculado, uso relevante, release nos últimos 12 meses; versão exata (sem `^`/`~`) e `package-lock.json` commitado; `npm audit --audit-level=low` sem achados. A regra entra no CLAUDE.md, ao lado da do Maven.
- **RN18 – Documentação.** CLAUDE.md: tabela do Modulith com `conversa` = `pedido, cliente, empresa, comum`, `carrinho` = `produto, empresa, comum`, `pedido` = `carrinho, empresa, comum`; "Estrutura da demo" com o `EmpresaAtual`, os controllers e endpoints de cada módulo e o `CanalAtendimento` em `conversa`; a convenção nova (endpoint REST de gestão fica no módulo dono do dado; o `simulador` continua só com a demo); endpoints movidos; comandos do front (`npm ci`, `npm run dev`, `npm test`, `npm run build` em `frontend/`); RN17. `components.puml` regenerado pelo `ModulosTest`.

## Critérios de aceite (testáveis)
- **CA01:** Dadas conversas da empresa em `AGUARDANDO_HUMANO`, `HUMANO`, `BOT` (recente) e `ENCERRADA`, quando o quadro é pedido, então cada uma está na sua coluna e a `ENCERRADA` não aparece.
- **CA02:** Dadas conversas em `BOT` com última mensagem do cliente há exatamente 24h e há 24h + 1 min, quando o quadro é pedido, então a primeira aparece e a segunda não; e `AGUARDANDO_HUMANO`/`HUMANO` antigas aparecem.
- **CA03:** Dadas várias conversas por coluna, quando o quadro é pedido, então a ordem segue a RN02.
- **CA04:** Dada uma conversa no `GET /api/conversas`, então nome de exibição (RN03), última mensagem com autor, `clienteId` e `pedidoId` seguem a RN04/RN05, inclusive para conversa sem mensagem e sem pedido.
- **CA05:** Dada uma conversa em `AGUARDANDO_HUMANO` com pedido, quando o detalhe é pedido, então vêm motivos, data do chamado, última mensagem do cliente e `pedidoId`; para conversa em `BOT`, sem dados de chamado.
- **CA06:** Dada uma conversa inexistente ou de outra empresa, quando o detalhe ou o assumir é pedido, então a resposta é 404 com `{"erro": ...}`.
- **CA07:** Dada uma conversa em `AGUARDANDO_HUMANO`, quando o atendente assume, então a resposta é 204, a conversa fica `HUMANO`, o chamado fica `ATENDIDO`, `CONVERSA_ASSUMIDA` é publicado, e o card passa para a coluna `HUMANO` mantendo o `pedidoId`.
- **CA08:** Dada uma conversa fora de `AGUARDANDO_HUMANO`, quando o atendente assume, então a resposta é 409 com a mensagem da RN07, nada muda e nenhum evento sai; com dois assumir simultâneos, um recebe 204 e o outro 409.
- **CA09:** Dada uma conversa em `HUMANO`, quando `chamarAtendente` é chamado, então estado, chamados e eventos ficam inalterados.
- **CA10:** Dada uma conversa em `HUMANO`, quando o cliente escreve, então a mensagem é gravada, `NOVA_MENSAGEM` sai, o agente não é chamado, nenhuma resposta é gravada e o texto devolvido é nulo.
- **CA11:** Dada uma conversa em `BOT`, quando o cliente escreve, então `NOVA_MENSAGEM` é publicado com `chamadoId` nulo.
- **CA12:** Dados pedidos finalizados em duas empresas, então cada empresa numera a partir de 1 sem repetir; depois do reset da demo, o próximo pedido continua a sequência; pedidos existentes antes da migration recebem números pela ordem de criação.
- **CA13:** `CarrinhoService.ver(empresaId, clienteId)` devolve vazio quando o carrinho `ABERTO` do cliente não é da empresa informada.
- **CA14:** Na tela, os cards aparecem na coluna certa só com os dados da conversa, sem pedido e sem carrinho (o quadro não chama `GET /api/pedidos` nem `GET /api/carrinhos`), coluna vazia mostra o texto da RN14 e falha de qualquer chamada mostra a mensagem de erro.
- **CA15:** Na tela, clicar num card abre o painel com o detalhe e, buscado nesse clique, o pedido com formas (conversa com `pedidoId`) ou os itens do carrinho do cliente (conversa sem pedido; "Carrinho vazio" sem itens), nunca os dois; "Assumir atendimento" só aparece em `AGUARDANDO_HUMANO`, chama o `POST` e recarrega; em 409 mostra a mensagem do `erro`.
- **CA16:** Na tela, um evento SSE recarrega o quadro (e o detalhe aberto); a reabertura da conexão recarrega o quadro.
- **CA17:** O tempo relativo segue as faixas da RN14 e é recalculado a cada minuto; última mensagem do bot tem o prefixo "Bot: "; motivos aparecem traduzidos.
- **CA18:** O CI roda o job `frontend` (lint, testes com cobertura ≥ 80%, build), o Dependabot cobre `/frontend`, e o CLAUDE.md tem as dependências novas dos módulos, os endpoints novos em cada módulo, os comandos do front e a RN17.
- **CA19:** Dados clientes com carrinho `ABERTO` na empresa, sem carrinho e de outra empresa, quando `GET /api/carrinhos?clienteId=` é pedido para cada um, então o primeiro vem com a soma das quantidades, o total e os itens com subtotal, e os outros dois com 0 itens, total 0 e itens vazios; `clienteId=abc` → 400.
- **CA20:** Dado um pedido da empresa, quando `GET /api/pedidos/{id}` é pedido, então vem com número, status e formas; pedido de outra empresa ou inexistente → 404 `{"erro"}`; id malformado → 400.

## Matriz de testes
Seams: **S1** API HTTP com banco real, um IT por módulo: `ConversaApiIT` (`/api/conversas`, `/api/chamados`), `CarrinhoApiIT` (`/api/carrinhos`), `PedidoApiIT` (`/api/pedidos/{id}`); **S2** `ConversaService` (unit, `ConversaServiceTest`); **S3** `AtendimentoService` (unit); **S4** `PedidoService` (integração, `PedidoServiceIT`); **S5** página Atendimentos (Vitest + Testing Library, `fetch` e `EventSource` falsos). Exceção declarada: T13 usa o `CarrinhoServiceIT` existente, porque a empresa do painel é fixa e o HTTP não alcança o caminho "carrinho de outra empresa".

| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA01, RN01 | S1: uma conversa por estado | partição | `AGUARDANDO_HUMANO`, `HUMANO`, `BOT` recente, `ENCERRADA` → cada uma na sua coluna; `ENCERRADA` ausente | integração |
| T02 | CA02, RN01 | S1: limite de 24h da coluna `BOT` | limite | última msg do cliente há 24h exatas → aparece; há 24h + 1 min → não aparece | integração |
| T03 | CA02, RN01 | S1: conversas fora de `BOT` com mensagem antiga | partição | `AGUARDANDO_HUMANO` e `HUMANO` com última msg há 3 dias → aparecem | integração |
| T04 | CA03, RN02 | S1: ordem de `AGUARDANDO_HUMANO` | decisão | dois chamados abertos (antigo e novo) → antigo primeiro, mesmo com mensagem mais recente nele | integração |
| T05 | CA03, RN02 | S1: ordem de `HUMANO`/`BOT` | decisão | duas conversas em `BOT` → a de mensagem mais recente primeiro | integração |
| T06 | CA04, RN03 | S1: nome de exibição | partição | com `nome`; só `nome_perfil`; nenhum → nome; nome_perfil; telefone | integração |
| T07 | CA04, RN04 | S1: última mensagem e autor | partição | última msg do bot → texto e autor `BOT`; conversa sem mensagem → `ultimaMensagem` nula | integração |
| T08 | CA19, RN04a, RN12, RN13 | S1 (`CarrinhoApiIT`): carrinho do cliente | partição + erro | cliente com carrinho 2× e 1× → 3 itens, total e itens com subtotal; cliente sem carrinho → 0, 0, vazio; cliente de outra empresa com carrinho → 0, 0, vazio; `clienteId=abc` → 400 | integração |
| T09 | CA04, RN05 | S1 (`ConversaApiIT`): `pedidoId` no quadro | partição | conversa com pedido em chamado → `pedidoId` do chamado mais recente; sem pedido → nulo | integração |
| T10 | CA05, RN06 | S1 (`ConversaApiIT`): detalhe em `AGUARDANDO_HUMANO` com pedido | partição | → motivos em ordem, data do chamado, última msg do cliente (não a do bot), `pedidoId` | integração |
| T11 | CA05, RN06 | S1 (`ConversaApiIT`): detalhe em `BOT` | partição | → motivos vazios, data do chamado nula, `pedidoId` nulo | integração |
| T12 | CA06, RN12, RN13 | S1 (`ConversaApiIT`): detalhe de conversa de outra empresa; id malformado | erro | conversa de outra empresa → 404 `{"erro"}`; id "abc" → 400 | integração |
| T13 | CA13, RN12 | `CarrinhoServiceIT`: `ver` com empresa errada | partição | carrinho `ABERTO` da empresa A, `ver(empresaB, cliente)` → vazio; `ver(empresaA, cliente)` → itens | integração |
| T14 | CA07, RN07, RN05 | S1: assumir com sucesso | estado (`AGUARDANDO_HUMANO` → `HUMANO`) | → 204; banco: conversa `HUMANO`, chamado `ATENDIDO`; quadro seguinte: card em `HUMANO` com o mesmo pedido | integração |
| T15 | CA06, CA08, RN07 | S1 (`ConversaApiIT`): assumir recusado | erro | conversa em `HUMANO` → 409 com a mensagem da RN07, conversa e chamado inalterados; conversa de outra empresa → 404 `{"erro"}` | integração |
| T16 | CA08, RN07 | S1: dois assumir simultâneos | concorrência | duas requisições paralelas na mesma conversa → uma 204 e uma 409 | integração |
| T17 | CA07, RN07, RN10 | S2: assumir publica evento | decisão (1 linha afetada) | → `CONVERSA_ASSUMIDA` com `empresaId`, `clienteId` e `chamadoId` | unit |
| T18 | CA08, RN07 | S2: assumir sem linha afetada, conversa existe | erro | → `ConversaNaoAguardaAtendenteException`, chamado não alterado, nenhum evento | unit |
| T19 | CA06, RN07 | S2: assumir de conversa inexistente | erro | → `ConversaNaoEncontradaException`, nenhum evento | unit |
| T20 | CA09, RN08 | S2: `chamarAtendente` em `HUMANO` | decisão | → estado `HUMANO`, nenhum chamado salvo/alterado, nenhum evento | unit |
| T21 | CA11, RN10 | S2: mensagem do cliente em `BOT` (substitui `deveRetornarBotSemEvento_quandoConversaEstaEmBot`, D12) | decisão | → retorna `BOT`, `NOVA_MENSAGEM` com `chamadoId` nulo | unit |
| T22 | CA10, RN09 | S3: mensagem do cliente em `HUMANO` | decisão (estado = `HUMANO`) | → agente nunca chamado, `registrarRespostaDoBot` nunca chamado, texto nulo, iterações vazias, fallback falso | unit |
| T23 | CA12, RN11 | S4: numeração por empresa | partição | 2 pedidos na empresa A e 1 na B → A: 1, 2; B: 1 | integração |
| T24 | CA12, RN11 | S4: reset não zera o contador | estado | 2 pedidos, `reiniciarDemo`, novo pedido → número 3 | integração |
| T25 | CA12, RN11 | S4: backfill da migration | partição | pedidos inseridos antes da V9 (via `PedidoSchemaIT`/Flyway target V8) → numerados por `criado_em` por empresa; contador = maior | integração |
| T26 | CA14, RN01, RN14 | S5: quadro carregado | partição | resposta com 1 card por coluna → cada card na coluna certa; coluna vazia → texto da RN14 | unit (componente) |
| T27 | CA14, RN14 | S5: falha ao carregar | erro | `GET /api/conversas` rejeita/500 → "Não foi possível carregar os atendimentos."; detalhe aberto e `GET /api/pedidos/{id}` 500 → mesma mensagem | unit (componente) |
| T28 | CA15, RN06, RN14 | S5: abrir detalhe e assumir | decisão | clique no card `AGUARDANDO_HUMANO` com `pedidoId` → `GET /api/pedidos/{id}`, painel com pedido e formas, sem carrinho (`GET /api/carrinhos` não chamado) e com botão; clique → `POST` e recarga; card `HUMANO` sem `pedidoId` → `GET /api/carrinhos?clienteId=`, painel com itens, sem pedido e sem botão; carrinho com 0 itens → "Carrinho vazio" | unit (componente) |
| T29 | CA15, RN14 | S5: assumir com 409 e 404 | erro | `POST` → 409 → mostra o `erro`; → 404 → painel fecha e quadro recarrega | unit (componente) |
| T30 | CA16, RN14 | S5: evento SSE e reconexão | decisão | `EventSource` falso emite mensagem → novo `GET` do quadro (e do detalhe aberto); `error` seguido de `open` → novo `GET` | unit (componente) |
| T31 | CA17, RN14 | S5: tempo relativo | limite | 30 s, 1 min, 59 min, 60 min, 23 h, 24 h → "agora", "há 1 min", "há 59 min", "há 1 h", "há 23 h", "há 1 d"; avanço do relógio falso em 1 min re-renderiza | unit |
| T32 | CA17, RN04, RN14 | S5: textos do card e do detalhe | partição | última msg com autor `BOT` → prefixo "Bot: "; motivos → textos traduzidos | unit (componente) |
| T33 | CA20, RN04b, RN12, RN13 | S1 (`PedidoApiIT`): pedido por id | partição + erro | pedido da empresa → 200 com número, status e formas; pedido de outra empresa → 404 `{"erro"}`; id inexistente → 404; `/api/pedidos/abc` → 400 | integração |
| T34 | CA14, RN04, RN14 | S5: card só com a conversa | decisão | quadro com um card com `pedidoId` e outro sem → nenhum mostra pedido nem carrinho, e nem `GET /api/pedidos` nem `GET /api/carrinhos` são chamados | unit (componente) |

## Casos de borda e erros
- **Vazio:** empresa sem conversas → três listas vazias (T26 cobre na tela); conversa sem mensagem (T07); cliente sem carrinho (T08); conversa sem chamado (T11).
- **Nulo:** sem nome e sem nome de perfil → telefone (T06); pedido nulo (T09).
- **Limite:** 24h exatas (T02); faixas do tempo relativo (T31).
- **Concorrência:** dois assumir (T16); assumir enquanto o cliente escreve: o `UPDATE` condicional decide; a mensagem só muda `ultima_mensagem_cliente_em`, sem conflito de estado.
- **Permissão:** sem login nesta fatia; conversa de outra empresa → 404 sem revelar que existe (T12).
- **Timeout/rede:** SSE caído → reconexão do `EventSource` e recarga (T30); falha de `GET` → mensagem e quadro anterior (T27).
- **Evento perdido:** a tela só depende do `GET`; um evento perdido é corrigido no próximo evento ou na reconexão.

## Impacto
- **Banco:** migration **V9** (`pedido.numero` + `UNIQUE (empresa_id, numero)`, tabela de contador por empresa com RLS ligado, backfill). Nenhuma mudança em `conversa`/`chamado` (os valores `HUMANO` e `ATENDIDO` já são aceitos pelos `CHECK`).
- **APIs públicas:** `/api/simulador/atendimento/*` saem; entram `/api/conversas/*`, `/api/chamados`, `/api/carrinhos` e `/api/pedidos/{id}`. Records públicos `ClienteResumo` e `PedidoResumo` ganham campos (construtores mudam nos testes); `CarrinhoService.ver` muda de assinatura (chamadores: `PedidoService`, `CarrinhoTool`/`ai`, `SimuladorController`); `AutorMensagem` vira público; `TipoEventoAtendimento` ganha um valor.
- **Comportamento existente:** cliente em `HUMANO` deixa de receber resposta; `NOVA_MENSAGEM` passa a sair também em `BOT` (mais eventos no SSE).
- **Modulith:** nenhum módulo novo; `conversa` passa a depender de `cliente` e `empresa`, `carrinho` e `pedido` de `empresa` (sem ciclo: `empresa` e `cliente` não dependem de ninguém); `conversa`, `carrinho` e `pedido` ganham controllers REST; `simulador` perde o `CanalAtendimento`; `components.puml` regenerado.
- **Segurança:** sem autenticação (como o simulador), aceito só na demo; o login é a próxima feature do painel.
- **Performance:** o quadro faz 1 requisição HTTP (conversas), e o detalhe 2 (conversa; depois o pedido ou o carrinho), cada uma com uma consulta por módulo, sem N+1; coluna `BOT` limitada a 24h.
- **CI:** job novo `frontend` (Node 22); Dependabot com `npm`.
- **Dados existentes:** pedidos atuais recebem número no backfill.

## Perguntas em aberto
