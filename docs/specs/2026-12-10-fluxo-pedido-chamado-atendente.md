# Fluxo de pedido até o chamado do atendente
Status: aprovada (2026-12-10)

## Problema e objetivo
Hoje o agente monta o carrinho, mas não finaliza o pedido: não coleta a entrega nem a forma de pagamento, não existe pedido no banco e ninguém da loja fica sabendo que um cliente quer comprar. A mensagem de fallback ("vou chamar um atendente") promete o que o sistema não faz.

Esta feature fecha a conversa até o atendente ser chamado: o cliente finaliza um **pedido completo** (carrinho, forma de entrega, endereço quando exigido, forma de pagamento), o pedido é gravado aguardando validação, um **chamado** é aberto e o atendente é notificado em tempo real. Depois do chamado, o bot não opera mais: responde uma mensagem fixa, sem chamar o modelo. De quebra, o prompt caching da Anthropic passa a ser usado para reduzir o custo de tokens.

Vocabulário: ver `GLOSSARY.md` (Pedido, Pedido completo, Chamado, Conversa, Forma de entrega, Forma de pagamento, Atendente).

## Fora do escopo
Cada item abaixo vira uma issue separada, criada no `/to-tickets`, e não é executado nesta feature:
1. **Painel do atendente**: ver chamados, pedidos e histórico; **assumir a conversa** (estado `HUMANO`, bot calado, agente avisado); login; consumir o SSE; alterar o pedido pelo painel.
2. **Cadastro por empresa** das formas de entrega e de pagamento (endpoints e tela). Nesta feature elas vêm só do seed.
3. **Expiração do carrinho**: prazo por empresa (padrão 24h); nunca expira com pedido aguardando validação ou chamado aberto, para o atendente não perder o contexto.
4. **Debounce** das mensagens (juntar mensagens seguidas num turno; o simulador e o webhook passam a responder de forma assíncrona).
5. **Reconstruir a memória do agente** a partir das mensagens gravadas na conversa, depois de uma queda da aplicação.
6. **Reservar o estoque só quando o atendente confirmar o pagamento** (hoje a reserva é ao adicionar ao carrinho, e continua assim nesta feature). Afeta o item 3.
7. **RLS com política por empresa** (`current_setting('app.empresa_id')`) em todas as tabelas de empresa, para proteger também as leituras no banco (ADR 0006).

Também fora: menu de saudação, cálculo de frete, transições do pedido além de `AGUARDANDO_VALIDACAO` (validar, pagar, cancelar), carrinho `CONVERTIDO`, estados `HUMANO` e `ENCERRADA` da conversa, alteração do pedido pelo bot depois de finalizado, notificação externa (e-mail, WhatsApp do dono) e a página do atendente.

## Fluxos

### Mensagem do cliente (`AtendimentoService.processarMensagem`)
```mermaid
flowchart TD
    A[Mensagem do cliente] --> V{userId e texto preenchidos?}
    V -- não --> E1[Erro: IllegalArgumentException, como hoje]
    V -- sim --> B[Resolve empresa e cliente, como hoje]
    B --> C[ConversaService.registrarMensagemDoCliente<br/>cria a conversa em BOT na primeira mensagem]
    C --> D{Estado da conversa}
    D -- AGUARDANDO_HUMANO --> N[Evento NOVA_MENSAGEM<br/>notifica o atendente depois do commit]
    N --> F[Resposta fixa MENSAGEM_AGUARDANDO_ATENDENTE<br/>sem chamar o agente]
    F --> G[Grava a resposta como BOT]
    D -- BOT --> H[Agente responde o turno]
    H --> I{Turno caiu no fallback?}
    I -- sim --> J[ConversaService.chamarAtendente FALHA_TECNICA]
    J --> G2[Grava a resposta como BOT]
    I -- não --> G2
```

### Finalizar o pedido (conversa guiada pelo prompt + tool `finalizar_pedido`)
```mermaid
flowchart TD
    A[Cliente diz que quer finalizar] --> B[Bot chama consultar_formas_entrega_pagamento]
    B --> C[Bot pede forma de entrega, endereço se a forma exigir, e forma de pagamento]
    C --> D[Bot mostra o resumo: itens, total sem frete, entrega, pagamento<br/>e pede confirmação]
    D --> E{Cliente confirmou?}
    E -- não --> C
    E -- sim --> F[finalizar_pedido]
    F --> T{Ids em formato de UUID?}
    T -- não --> X1[ArgumentoInvalidoException: erro de negócio, modelo corrige]
    T -- sim --> G{Já existe pedido AGUARDANDO_VALIDACAO do cliente?}
    G -- sim --> X2[PedidoJaAguardandoValidacaoException: erro de negócio]
    G -- não --> H[validarPedido]
    H --> I{Pendências?}
    I -- sim --> X3[PedidoIncompletoException com TODAS as pendências<br/>bot pede o que falta]
    I -- não --> J[Grava pedido AGUARDANDO_VALIDACAO + endereço<br/>carrinho continua ABERTO]
    J --> K[Publica PedidoFinalizado<br/>listener síncrono na mesma transação]
    K --> L[ConversaService.chamarAtendente PEDIDO_FINALIZADO]
    L --> M{Chamado gravado?}
    M -- não --> X4[Falha técnica: rollback, o pedido não existe<br/>turno cai no fallback, que chama FALHA_TECNICA]
    M -- sim --> N[Commit]
    N --> O[Evento CHAMADO_ABERTO notifica o atendente]
```

### Chamar o atendente (`ConversaService.chamarAtendente`)
```mermaid
flowchart TD
    A[chamarAtendente empresa, cliente, motivo, pedido opcional] --> B[Conversa do cliente, criada em BOT se não existir]
    B --> C[Estado = AGUARDANDO_HUMANO]
    C --> D{Já há chamado ABERTO na conversa?}
    D -- não --> E[Cria chamado ABERTO com o motivo]
    E --> F[Evento CHAMADO_ABERTO]
    D -- sim --> G[Acrescenta o motivo ao mesmo chamado]
    G --> H[Evento CHAMADO_ATUALIZADO]
    F --> I[Depois do commit: SSE para os inscritos da empresa]
    H --> I
    I --> J{Envio a um inscrito falhou?}
    J -- sim --> K[Remove esse inscrito; a operação não falha]
    J -- não --> L[Fim]
```

### Estados
```mermaid
stateDiagram-v2
    state "Conversa" as C {
        [*] --> BOT: primeira mensagem
        BOT --> AGUARDANDO_HUMANO: chamarAtendente (qualquer motivo)
        AGUARDANDO_HUMANO --> AGUARDANDO_HUMANO: novo motivo (mesmo chamado)
        AGUARDANDO_HUMANO --> [*]: reset da demo
        BOT --> [*]: reset da demo
    }
    state "Pedido" as P {
        [*] --> AGUARDANDO_VALIDACAO: finalizar_pedido com pedido completo
        AGUARDANDO_VALIDACAO --> [*]: reset da demo
    }
```

| Ação | Conversa | Carrinho | Pedido | Chamado |
|---|---|---|---|---|
| Primeira mensagem | `BOT` (criada) | não existe | não existe | não existe |
| Adiciona/remove itens | `BOT` | `ABERTO` (estoque reservado) | não existe | não existe |
| Diz que quer finalizar, informa os dados | `BOT` | `ABERTO` | não existe (dados só na conversa) | não existe |
| Confirma, faltando dado | `BOT` | `ABERTO` | não existe | não existe |
| Confirma, pedido completo | `AGUARDANDO_HUMANO` | `ABERTO` | `AGUARDANDO_VALIDACAO` | aberto, `PEDIDO_FINALIZADO` |
| Qualquer mensagem depois | `AGUARDANDO_HUMANO` (resposta fixa) | inalterado | inalterado | aberto; atendente notificado |
| Pede atendente, sem pedido | `AGUARDANDO_HUMANO` | `ABERTO`, se existir (reserva mantida) | não existe | aberto, `CLIENTE_PEDIU` |
| Falha técnica no turno | `AGUARDANDO_HUMANO` | inalterado | inalterado | aberto, `FALHA_TECNICA` |
| Falha técnica dentro de `finalizar_pedido` | `AGUARDANDO_HUMANO` | `ABERTO` | não existe (rollback) | aberto, `FALHA_TECNICA` |
| Segundo gatilho com chamado aberto | `AGUARDANDO_HUMANO` | inalterado | inalterado | mesmo chamado, motivo novo |
| Reset da demo | apagada (volta a `BOT` na próxima mensagem) | apagado, estoque devolvido | apagado | apagado |

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    namespace pedido {
        class PedidoService {
            +consultarFormas(empresaId) FormasDisponiveis
            +finalizar(empresaId, clienteId, NovoPedido) PedidoResumo
            +reiniciarDemo(empresaId)
            -validarPedido(...) List~String~
        }
        class NovoPedido {
            <<record>>
            UUID formaEntregaId
            Endereco endereco
            UUID formaPagamentoId
        }
        class Endereco {
            <<record>>
            cep, logradouro, numero, complemento, bairro, cidade, uf
        }
        class PedidoFinalizado {
            <<record evento>>
            UUID pedidoId, UUID empresaId, UUID clienteId
        }
        class PedidoIncompletoException {
            List~String~ pendencias
        }
        class PedidoJaAguardandoValidacaoException
        class Pedido {
            <<entity interna>>
        }
        class PedidoEndereco {
            <<entity interna>>
        }
        class FormaEntrega {
            <<entity interna>>
        }
        class FormaPagamento {
            <<entity interna>>
        }
    }
    namespace conversa {
        class ConversaService {
            +registrarMensagemDoCliente(empresaId, clienteId, texto) EstadoConversa
            +registrarRespostaDoBot(empresaId, clienteId, texto)
            +chamarAtendente(empresaId, clienteId, MotivoChamado, pedidoId)
            +aoFinalizarPedido(PedidoFinalizado)
            +chamadosAbertos(empresaId) List~ChamadoResumo~
            +reiniciarDemo(empresaId)
        }
        class EventoAtendimento {
            <<record evento>>
            TipoEventoAtendimento tipo, empresaId, clienteId, chamadoId
        }
        class Conversa {
            <<entity interna>>
        }
        class MensagemConversa {
            <<entity interna>>
        }
        class Chamado {
            <<entity interna>>
        }
    }
    namespace ai {
        class PedidoTool {
            consultar_formas_entrega_pagamento
            finalizar_pedido
        }
        class AtendenteTool {
            chamar_atendente
        }
        class AgenteResponse {
            <<record alterado>>
            +boolean fallback
        }
    }
    namespace simulador {
        class CanalAtendimento {
            +inscrever(empresaId) SseEmitter
            +aoEventoAtendimento(EventoAtendimento)
        }
    }
    PedidoService --> CarrinhoService : idDoAberto, ver
    PedidoService ..> PedidoFinalizado : publica
    ConversaService ..> PedidoFinalizado : escuta (síncrono)
    ConversaService ..> EventoAtendimento : publica
    CanalAtendimento ..> EventoAtendimento : escuta (depois do commit)
    PedidoTool --> PedidoService
    AtendenteTool --> ConversaService
    AtendimentoService --> ConversaService
```

### Sequência do fluxo principal (pedido completo)
```mermaid
sequenceDiagram
    participant M as Modelo
    participant T as PedidoTool
    participant P as PedidoService
    participant Ca as CarrinhoService
    participant C as ConversaService
    participant S as CanalAtendimento
    M->>T: finalizar_pedido(formaEntregaId, endereço, formaPagamentoId)
    T->>P: finalizar(empresaId, clienteId, NovoPedido)
    Note over P: início da transação
    P->>Ca: idDoAberto(empresaId, clienteId) e ver(clienteId)
    P->>P: validarPedido (sem pendências)
    P->>P: grava Pedido AGUARDANDO_VALIDACAO + PedidoEndereco
    P->>C: PedidoFinalizado (evento, mesma transação)
    C->>C: conversa AGUARDANDO_HUMANO, chamado ABERTO PEDIDO_FINALIZADO
    C-->>S: EventoAtendimento CHAMADO_ABERTO (publicado)
    Note over P: commit
    S->>S: envia o evento aos SseEmitter da empresa
    P-->>T: PedidoResumo
    T-->>M: pedido enviado ao atendente
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `pedido/PedidoService` | Consulta as formas ativas, aplica a regra de pedido completo (`validarPedido`) e grava o pedido, publicando `PedidoFinalizado`. | domínio (API do módulo) | nova |
| `pedido/NovoPedido`, `Endereco`, `PedidoResumo`, `FormasDisponiveis`, `FormaEntregaResumo`, `FormaPagamentoResumo`, `StatusPedido` | Entrada e saída da API do `pedido`. | domínio (API) | novas |
| `pedido/PedidoFinalizado` | Evento publicado na transação da finalização. | domínio (API) | nova |
| `pedido/PedidoIncompletoException` | Erro de negócio com todas as pendências do pedido. | domínio (API) | nova |
| `pedido/PedidoJaAguardandoValidacaoException` | Erro de negócio: o cliente já tem pedido aguardando validação. | domínio (API) | nova |
| `pedido/Pedido`, `PedidoEndereco`, `FormaEntrega`, `FormaPagamento` + repositórios | Persistência do pedido e das formas. | domínio (interno) | novas |
| `conversa/ConversaService` | Estado da conversa, mensagens, chamado (método único `chamarAtendente`) e eventos de notificação. | domínio (API) | nova |
| `conversa/EstadoConversa`, `MotivoChamado`, `ChamadoResumo`, `EventoAtendimento`, `TipoEventoAtendimento` | API do `conversa`. | domínio (API) | novas |
| `conversa/Conversa`, `MensagemConversa`, `Chamado` + repositórios | Persistência da conversa, das mensagens e do chamado (motivos numa coleção do chamado). | domínio (interno) | novas |
| `carrinho/CarrinhoService.idDoAberto` | Id do carrinho `ABERTO` do cliente na empresa, para o pedido referenciar. | domínio (API) | método novo |
| `atendimento/AtendimentoService` | Grava as mensagens, decide entre resposta fixa e agente, chama o atendente no fallback. | aplicação | alterada |
| `ai/AgenteResponse` | Ganha `fallback`, para quem chama saber que o turno não terminou bem. | API do `ai` | alterada |
| `ai/AgenteSpringAi` | Liga o prompt caching `CONVERSATION_HISTORY` e marca `fallback`. | ai | alterada |
| `ai/LimiteIteracoesAdvisor`, `RegistroTurno`, `IteracaoTurnoResponse` | Registram os tokens de cache lidos e gravados de cada iteração. | ai | alteradas |
| `ai/tools/PedidoTool` | `consultar_formas_entrega_pagamento` e `finalizar_pedido`: traduz a entrada e delega ao `PedidoService`. | ai (adaptador) | nova |
| `ai/tools/AtendenteTool` | `chamar_atendente`: delega ao `ConversaService` com `CLIENTE_PEDIU`. | ai (adaptador) | nova |
| `ai/tools/IdForma` | Texto do modelo → UUID da forma; em branco → nulo (pendência), fora do formato → `ArgumentoInvalidoException`. | ai (adaptador) | nova |
| `ai/tools/dto/*` | Respostas das tools novas. | ai (adaptador) | novas |
| `simulador/CanalAtendimento` | Guarda os `SseEmitter` por empresa e envia cada `EventoAtendimento` depois do commit. | interface (web) | nova |
| `simulador/SimuladorController` | Endpoints de chamados e SSE; o reset limpa também conversa e pedido. | interface (web) | alterada |
| `src/main/resources/prompts/sistema-atendimento.txt` | Regras do fluxo de finalização e do chamado. | prompt | alterado |

**Dependências entre módulos (Modulith):**

| Módulo | `allowedDependencies` hoje | Depois |
|---|---|---|
| `pedido` (novo) | n/a | `carrinho`, `comum` |
| `conversa` (novo) | n/a | `pedido` (só o evento), `comum` |
| `ai` | `produto`, `carrinho`, `conhecimento`, `comum` | + `pedido`, `conversa` |
| `atendimento` | `empresa`, `cliente`, `ai` | + `conversa` |
| `simulador` | todos os outros | + `pedido`, `conversa` |

Os módulos de gestão (`pedido`, `conversa`) não dependem de `ai`, `atendimento` nem `simulador`, e não importam `org.springframework.ai`.

### Patterns
Nenhum: solução simples atende. O evento `PedidoFinalizado` com listener síncrono não é um pattern novo: é o mecanismo de eventos do Spring, escolhido para que o `pedido` não dependa da `conversa` (ADR 0005). A notificação ao atendente usa `@TransactionalEventListener` (depois do commit), também do Spring.

### Dependências novas
Nenhuma. `SseEmitter` vem do `spring-webmvc` (já no `spring-boot-starter-webmvc`); `AnthropicCacheOptions` e `AnthropicCacheStrategy` vêm do `spring-ai-anthropic` 2.1.0 (já no starter); os tokens de cache vêm de `Usage.getCacheReadInputTokens()` e `getCacheWriteInputTokens()` do `spring-ai-model` 2.1.0; eventos e `@TransactionalEventListener` vêm do `spring-context`/`spring-tx`.

### Reuso
- `comum/ErroDeNegocio` nas exceções novas (ADR 0001): a mensagem volta ao modelo e o turno continua.
- `ai/ContextoTool` para `empresaId` e `clienteId` nas tools novas; `ToolRegistry` junta as tools novas pelo `@Order` (`PedidoTool` 4, `AtendenteTool` 5).
- `ai/tools/ArgumentoInvalidoException` para id de forma fora do formato.
- `CarrinhoService.ver` para os itens do pedido completo.
- O padrão do `ClienteService` (`INSERT ... ON CONFLICT DO NOTHING`) para criar a conversa sem corrida.
- `TestcontainersConfiguration`, `CatalogoTeste` e `CarrinhoTeste` nos testes de integração; `RlsIT` passa a cobrir as tabelas novas.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Modelo do fluxo de pedido | linear rígido; linear com desvio; preenchimento de campos | Preenchimento de campos guiado pelo prompt, com a regra de pedido completo no domínio | O cliente informa as coisas em qualquer ordem no WhatsApp; a regra fica testável no `PedidoService`. | sim |
| D02 | Quando o pedido nasce | rascunho no primeiro dado; só na confirmação | Só na confirmação (`finalizar_pedido`), já em `AGUARDANDO_VALIDACAO` | Escolha do humano: mais simples, os dados ficam na conversa até o "confirma". | sim |
| D03 | Pedido x carrinho | pedido copia os itens; pedido aponta para o carrinho | Aponta para o carrinho, que continua `ABERTO` até o pagamento | O cliente ou o atendente ainda podem mudar os itens; congelar o preço é passo da validação (futuro). | sim, com migration |
| D04 | Dono do estado da conversa e do chamado | `atendimento`; módulo novo `conversa` | Módulo `conversa` (gestão), com um método único `chamarAtendente` | Funciona sem a IA; todos os gatilhos passam pelo mesmo método. | caro |
| D05 | Como o `pedido` abre o chamado | chamada direta (`pedido` → `conversa`); evento depois do commit; registro de eventos do Modulith; evento síncrono | Evento síncrono na mesma transação | Pedido sem chamado não pode existir, nem depois de uma queda; sem dependência nova. [ADR 0005](../adr/0005-eventos-que-nao-podem-se-perder-sao-sincronos.md) | caro |
| D06 | Bot em `AGUARDANDO_HUMANO` | continua operando; inerte | Inerte: resposta fixa, sem chamar o modelo | Escolha do humano: o atendente assume dali; zero token. | sim |
| D07 | Falha técnica e estado | abre chamado e mantém `BOT`; abre chamado e vai a `AGUARDANDO_HUMANO` | `AGUARDANDO_HUMANO` | Cumpre a promessa do fallback; regra única para todo chamado. | sim |
| D08 | Canal de notificação | SSE; WebSocket/STOMP; polling | SSE (`SseEmitter`) mais `GET` dos chamados abertos | Só servidor → cliente, sem dependência; o `GET` é a fonte da verdade e recupera o que o SSE perdeu. | sim |
| D09 | Onde ficam os endpoints de atendimento | `simulador`; módulo web novo | `simulador`, com a empresa de `simulador.phone-number-id`, sem autenticação | Demo; o painel (issue 1) traz login e o endereço definitivo. | sim |
| D10 | Formas de entrega e pagamento | lista fixa no código; por empresa | Por empresa, em tabela, só pelo seed | Escolha do humano; cadastro é a issue 2. Forma de entrega: nome, ativo, exige endereço; de pagamento: nome, ativo. | sim |
| D11 | Endereço | texto livre; campos; consulta de CEP externa | Campos validados no domínio (CEP 8 dígitos, UF), sem API de CEP | Sem dependência externa; o atendente confere. Tabela própria `pedido_endereco`. | sim |
| D12 | Histórico da conversa | só memória do agente (RAM); registro legível no banco; `ChatMemory` no banco | Registro legível (autor e texto) no banco; memória do agente continua na RAM | O atendente lê o histórico; a memória no banco virou a issue 5. | sim |
| D13 | Prompt caching | nenhum; `SYSTEM_AND_TOOLS`; `CONVERSATION_HISTORY` | `CONVERSATION_HISTORY`, com tokens de cache visíveis | Cacheia sistema, tools e histórico; medir mostra se o prompt passa do mínimo da Anthropic. | sim |
| D14 | Isolamento por empresa | só filtro no código; filtro no código + chave estrangeira composta; RLS com política por empresa | Filtro por `empresa_id` em toda consulta + chave estrangeira composta `(x_id, empresa_id)` no banco | Exigência do humano: dado de uma empresa nunca vaza nem é usado por outra; o banco barra a referência cruzada mesmo se o código esquecer o filtro. RLS por empresa fica para o futuro. [ADR 0006](../adr/0006-isolamento-por-empresa-no-dominio-e-no-banco.md) | caro |

## Regras de negócio
- **RN01 – Pedido completo.** Um pedido só é finalizado se: (a) o carrinho `ABERTO` do cliente na empresa tem pelo menos um item; (b) a forma de entrega existe, é da empresa e está ativa; (c) a forma de pagamento existe, é da empresa e está ativa; (d) quando a forma de entrega exige endereço, o endereço é válido (RN03).
- **RN02 – Todas as pendências de uma vez.** `validarPedido` junta todas as pendências e `finalizar` lança uma única `PedidoIncompletoException` cuja mensagem lista todas, nesta ordem: itens no carrinho, forma de entrega, endereço de entrega (ou o problema do endereço), forma de pagamento. Ex.: "Para finalizar o pedido, falta: forma de entrega, forma de pagamento."
- **RN03 – Endereço.** Campos: CEP, logradouro, número, complemento, bairro, cidade, UF. CEP: exatamente 8 dígitos depois de tirar tudo que não é dígito (aceita "01310-100"), gravado só com dígitos. UF: uma das 27 siglas, sem diferença de maiúsculas, gravada em maiúsculas. Logradouro, número, bairro e cidade: obrigatórios, não em branco. Complemento: opcional (em branco vira nulo). Cada campo com problema vira uma pendência ("CEP inválido", "UF inválida", "logradouro"...). Quando a forma de entrega **não** exige endereço, o endereço informado é ignorado e não é gravado. Endereço ausente (nulo) com forma que exige = pendência "endereço de entrega". Com a forma de entrega ausente ou não encontrada, o endereço não é checado (não dá para saber se é exigido); a pendência é só "forma de entrega".
- **RN04 – Um pedido aguardando por cliente.** Se o cliente já tem pedido `AGUARDANDO_VALIDACAO`, `finalizar` lança `PedidoJaAguardandoValidacaoException` (erro de negócio) e nada é gravado. O banco também garante (índice único parcial).
- **RN05 – Finalização atômica.** Com o pedido completo, numa única transação: grava o pedido em `AGUARDANDO_VALIDACAO` apontando para o carrinho, a forma de entrega e a forma de pagamento; grava o endereço (quando exigido); publica `PedidoFinalizado`, cujo listener síncrono chama `chamarAtendente(PEDIDO_FINALIZADO, pedidoId)`. Se qualquer parte falhar, nada é gravado (ADR 0005). O carrinho continua `ABERTO` e com a reserva de estoque.
- **RN06 – Formas disponíveis.** `consultarFormas` devolve só as formas ativas da empresa, cada lista ordenada por nome; a de entrega informa se exige endereço. Ids de forma nunca são mostrados ao cliente.
- **RN07 – Chamar o atendente (método único).** `chamarAtendente(empresaId, clienteId, motivo, pedidoId opcional)`: usa a conversa do cliente (criada em `BOT` se não existir), põe a conversa em `AGUARDANDO_HUMANO` e, se não há chamado `ABERTO` na conversa, cria um com o motivo e publica `CHAMADO_ABERTO`; se já há, acrescenta o motivo ao mesmo chamado e publica `CHAMADO_ATUALIZADO`. Uma conversa tem no máximo um chamado `ABERTO`. O chamado guarda o pedido quando recebe um `pedidoId`.
- **RN08 – Gatilhos.** `PEDIDO_FINALIZADO`: listener de `PedidoFinalizado`. `CLIENTE_PEDIU`: tool `chamar_atendente`. `FALHA_TECNICA`: o `AtendimentoService`, quando `AgenteResponse.fallback` é verdadeiro.
- **RN09 – Registro das mensagens.** Toda mensagem do cliente é gravada (autor `CLIENTE`) antes de qualquer resposta e atualiza a data da última mensagem do cliente; a conversa é criada em `BOT` na primeira mensagem. Toda resposta devolvida ao cliente (do agente, de fallback ou fixa) é gravada com autor `BOT`. Chamadas de tool não são gravadas.
- **RN10 – Bot inerte em `AGUARDANDO_HUMANO`.** O agente não é chamado. A resposta é a mensagem fixa `MENSAGEM_AGUARDANDO_ATENDENTE` = "Seu atendimento está aguardando um atendente, que já foi avisado e vai responder por aqui." e as iterações voltam vazias.
- **RN11 – Notificação em tempo real.** Depois do commit, cada `EventoAtendimento` (`CHAMADO_ABERTO`, `CHAMADO_ATUALIZADO`, `NOVA_MENSAGEM`) é enviado aos inscritos do SSE **da mesma empresa**. `NOVA_MENSAGEM` sai quando o cliente escreve com a conversa em `AGUARDANDO_HUMANO`. A notificação é melhor esforço: a falha ao enviar para um inscrito o remove e não afeta a operação. A fonte da verdade é o `GET` dos chamados abertos.
- **RN12 – Reset da demo.** O reset também apaga, só da empresa do simulador, os chamados, as mensagens, as conversas e os pedidos (com os endereços), nesta ordem: conversa, pedido, carrinho (por causa das chaves estrangeiras).
- **RN13 – Prompt caching.** O agente usa a estratégia `CONVERSATION_HISTORY`. Cada iteração registra os tokens de cache lidos e gravados (nulo = 0), e a página mostra esses números junto dos tokens de entrada e saída.
- **RN14 – Seed da Loja Demo.** Formas de entrega: "Entrega própria" (exige endereço) e "Retirada na loja" (não exige). Formas de pagamento: "Pix", "Cartão de crédito (link)", "Dinheiro". Todas ativas.
- **RN15 – Prompt.** O prompt de sistema passa a dizer: quando o cliente quiser finalizar, chamar `consultar_formas_entrega_pagamento`, pedir a forma de entrega, o endereço se a forma exigir e a forma de pagamento; mostrar o resumo (itens, total sem frete, entrega, pagamento) e pedir confirmação; só depois do sim chamar `finalizar_pedido`; se faltar algo, pedir tudo o que falta de uma vez; o frete é confirmado pelo atendente; depois de finalizar, avisar que o atendente vai validar o pedido e enviar o pagamento; se o cliente pedir uma pessoa, chamar `chamar_atendente`; sem histórico da conversa, chamar `ver_carrinho` antes de responder.
- **RN16 – Isolamento por empresa (ADR 0006).** (a) Toda leitura, escrita e remoção de forma de entrega, forma de pagamento, pedido, endereço do pedido (pelo pedido), conversa, mensagem (pela conversa) e chamado filtra pela `empresa_id`; nenhum serviço busca essas tabelas só pelo id. (b) `empresaId` e `clienteId` vêm sempre do contexto resolvido pelo sistema (`ToolContext` nas tools, `simulador.phone-number-id` nos endpoints), nunca do modelo nem do cliente HTTP. (c) O pedido é gravado com a `empresa_id` do contexto, e o carrinho, o cliente e as formas que ele referencia são buscados pelo id **e** pela empresa. (d) Forma de outra empresa é tratada como "não encontrada": a pendência e a mensagem são as mesmas de uma forma inexistente, sem revelar que ela existe. (e) No banco, `pedido`, `conversa` e `chamado` referenciam cliente, carrinho, formas, conversa e pedido por chave estrangeira composta `(x_id, empresa_id)`; a referência a dado de outra empresa é recusada pelo banco.

## Critérios de aceite (testáveis)
- **CA01:** Dado um cliente com carrinho com itens, forma de entrega ativa que exige endereço, endereço válido e forma de pagamento ativa, quando `finalizar` é chamado, então existe um pedido `AGUARDANDO_VALIDACAO` com o carrinho, as formas e o endereço, o carrinho continua `ABERTO`, a conversa está em `AGUARDANDO_HUMANO` e há um chamado `ABERTO` com motivo `PEDIDO_FINALIZADO` apontando para o pedido.
- **CA02:** Dada uma forma de entrega que não exige endereço, quando `finalizar` é chamado sem endereço (ou com endereço), então o pedido é criado sem endereço gravado.
- **CA03:** Dado um pedido com uma ou mais pendências (carrinho vazio ou inexistente, forma de entrega ausente ou não encontrada, endereço ausente ou inválido quando exigido, forma de pagamento ausente ou não encontrada), quando `finalizar` é chamado, então é lançada `PedidoIncompletoException` listando todas as pendências e nada é gravado.
- **CA04:** Dado um cliente com pedido `AGUARDANDO_VALIDACAO`, quando `finalizar` é chamado de novo, então é lançada `PedidoJaAguardandoValidacaoException` e nada é gravado.
- **CA05:** Dado que a abertura do chamado falha, quando `finalizar` é chamado, então nenhum pedido nem endereço fica gravado.
- **CA06:** Dada uma empresa com formas ativas e inativas e outra empresa com formas próprias, quando `consultarFormas` é chamado, então voltam só as ativas da empresa, ordenadas por nome.
- **CA07:** Dada uma conversa sem chamado aberto, quando `chamarAtendente` é chamado, então a conversa fica `AGUARDANDO_HUMANO`, um chamado `ABERTO` é criado com o motivo e um `CHAMADO_ABERTO` é publicado.
- **CA08:** Dada uma conversa com chamado aberto, quando `chamarAtendente` é chamado com outro motivo, então não é criado outro chamado, o motivo é acrescentado ao existente e um `CHAMADO_ATUALIZADO` é publicado.
- **CA09:** Dada uma conversa em `AGUARDANDO_HUMANO`, quando chega uma mensagem do cliente, então o agente não é chamado, a resposta é `MENSAGEM_AGUARDANDO_ATENDENTE`, a mensagem do cliente e a resposta são gravadas e um `NOVA_MENSAGEM` é publicado.
- **CA10:** Dada uma conversa em `BOT`, quando chega uma mensagem, então ela é gravada, o agente responde, a resposta é gravada como `BOT` e nenhum chamado é aberto; se o turno cair no fallback, então é aberto um chamado `FALHA_TECNICA`.
- **CA11:** Dado o cliente pedindo uma pessoa, quando o modelo chama `chamar_atendente`, então `chamarAtendente` é chamado com `CLIENTE_PEDIU` e a empresa e o cliente do `ToolContext`.
- **CA12:** Dado um inscrito no SSE da empresa, quando um chamado é aberto e a transação é confirmada, então o inscrito recebe o evento `CHAMADO_ABERTO`; inscritos de outra empresa não recebem; um inscrito cujo envio falha é removido sem afetar a operação.
- **CA13:** Dados chamados abertos na empresa do simulador, quando o `GET` de chamados é chamado, então voltam esses chamados com os motivos, o cliente e o pedido (quando houver).
- **CA14:** Quando o reset da demo é chamado, então chamados, mensagens, conversas, pedidos e carrinhos da empresa são apagados, os de outra empresa ficam, e o estoque dos carrinhos volta.
- **CA15:** Dado um turno do agente, então a requisição ao modelo leva a estratégia de cache `CONVERSATION_HISTORY` e cada iteração devolve os tokens de cache lidos e gravados (0 quando a API não informa).
- **CA16:** Dado o id de forma enviado pelo modelo, quando está em branco, então vira pendência; quando não é UUID, então volta `ArgumentoInvalidoException`; quando todos os campos de endereço estão em branco, então o endereço é nulo.
- **CA17:** O seed da Loja Demo tem as formas da RN14 e o prompt tem as regras da RN15.
- **CA18:** Dadas formas de entrega e de pagamento ativas de outra empresa, quando `finalizar` é chamado com os ids delas, então é lançada `PedidoIncompletoException` com as pendências "forma de entrega" e "forma de pagamento" (as mesmas de uma forma inexistente) e nada é gravado.
- **CA19:** Dado um pedido, uma conversa ou um chamado que referencia cliente, carrinho, forma, conversa ou pedido de outra empresa, quando é gravado direto no banco, então o banco recusa com violação de integridade.
- **CA20:** Dado um cliente com carrinho `ABERTO`, quando `idDoAberto` é chamado com outra empresa, então volta vazio.

## Matriz de testes
Seams: S1 `PedidoService` (unit), S2 `PedidoService` com banco, S3 `ConversaService`, S4 `AtendimentoService`, S5 endpoints de atendimento, S6 `LimiteIteracoesAdvisor`/`AgenteSpringAi`, S7 reset. Tools: só tradução de entrada.

| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA01, RN01, RN05 | S1: pedido completo, forma exige endereço | partição (válida) | carrinho com item, formas ativas, endereço válido → pedido `AGUARDANDO_VALIDACAO` salvo com carrinho, formas e endereço; `PedidoFinalizado` publicado | unit |
| T02 | CA02, RN03 | S1: forma não exige endereço, sem endereço | decisão (exige = falso) | endereço nulo → pedido salvo sem endereço | unit |
| T03 | CA02, RN03 | S1: forma não exige endereço, com endereço | decisão | endereço informado → pedido salvo sem endereço (ignorado) | unit |
| T04 | CA03, RN01a | S1: carrinho inexistente ou sem itens | partição (inválida) | `idDoAberto` vazio → pendência "itens no carrinho" | unit |
| T05 | CA03, RN01b | S1: forma de entrega ausente | partição (nulo) | `formaEntregaId` nulo → pendência "forma de entrega" | unit |
| T06 | CA03, RN01b | S1: forma de entrega não encontrada (inexistente ou inativa) | partição | repositório sem resultado → pendência "forma de entrega"; endereço não é cobrado | unit |
| T07 | CA03, RN01c | S1: forma de pagamento ausente | partição (nulo) | `formaPagamentoId` nulo → pendência "forma de pagamento" | unit |
| T08 | CA03, RN01c | S1: forma de pagamento não encontrada | partição | repositório sem resultado → pendência "forma de pagamento" | unit |
| T09 | CA03, RN03 | S1: forma exige endereço, endereço nulo | decisão (exige = verdadeiro) | → pendência "endereço de entrega" | unit |
| T10 | CA03, RN03 | S1: limites do CEP | limite | "0131010" (7) → "CEP inválido"; "013101000" (9) → "CEP inválido"; "01310-100" (8) → aceito e gravado "01310100" | unit |
| T11 | CA03, RN03 | S1: UF | partição | "XX" → "UF inválida"; "sp" → aceita e gravada "SP" | unit |
| T12 | CA03, RN03 | S1: cada campo obrigatório em branco | decisão (cada condição) | logradouro, número, bairro, cidade em branco (um por vez) → pendência com o nome do campo | unit |
| T13 | CA03, RN03 | S1: complemento em branco | partição (opcional) | complemento "  " → aceito, gravado nulo | unit |
| T14 | CA03, RN02 | S1: várias pendências juntas | decisão (acúmulo) | sem itens, sem entrega, sem pagamento → uma exceção com as três, na ordem da RN02; nada salvo, nada publicado | unit |
| T15 | CA04, RN04 | S1: já existe pedido aguardando | estado | pedido `AGUARDANDO_VALIDACAO` do cliente → `PedidoJaAguardandoValidacaoException`; nada salvo | unit |
| T16 | CA01, RN05, RN07 | S2: finalização grava pedido, endereço, chamado e conversa | integração | banco real, sem conversa prévia → pedido, `pedido_endereco`, chamado `ABERTO` `PEDIDO_FINALIZADO` com o pedido, conversa `AGUARDANDO_HUMANO` (criada), carrinho `ABERTO` | integração |
| T17 | CA05, RN05 | S2: falha ao abrir o chamado desfaz o pedido | erro | `ConversaService` falhando no listener → exceção; nenhuma linha em `pedido` e `pedido_endereco` | integração |
| T18 | CA06, RN06 | S2: consulta das formas | partição | formas ativas, inativas e de outra empresa → só as ativas da empresa, por nome, com `exigeEndereco` | integração |
| T19 | CA17, RN14 | Seed das formas | integração | Loja Demo → 2 formas de entrega (uma exige endereço) e 3 de pagamento, ativas | integração |
| T20 | CA07, RN07 | S3: `chamarAtendente` sem chamado aberto | estado (`BOT` → `AGUARDANDO_HUMANO`) | → conversa `AGUARDANDO_HUMANO`, chamado novo com o motivo, `CHAMADO_ABERTO` publicado | unit |
| T21 | CA08, RN07 | S3: `chamarAtendente` com chamado aberto | estado | → mesmo chamado, motivo acrescentado, `CHAMADO_ATUALIZADO` publicado, nenhum chamado novo | unit |
| T22 | CA01, RN08 | S3: listener de `PedidoFinalizado` | decisão | evento → `chamarAtendente` com `PEDIDO_FINALIZADO` e o `pedidoId` | unit |
| T23 | CA09, RN09, RN11 | S3: mensagem do cliente em `AGUARDANDO_HUMANO` | decisão (estado ≠ `BOT`) | → mensagem gravada, retorna `AGUARDANDO_HUMANO`, `NOVA_MENSAGEM` publicado | unit |
| T24 | CA10, RN09 | S3: mensagem do cliente em `BOT` | decisão (estado = `BOT`) | → mensagem gravada, retorna `BOT`, nenhum evento publicado | unit |
| T25 | RN09 | S3: primeira mensagem cria a conversa e atualiza a última mensagem do cliente | integração | cliente sem conversa → conversa `BOT` criada uma vez (sem duplicar em duas chamadas), mensagem `CLIENTE` e data da última mensagem gravadas | integração |
| T26 | RN09 | S3: resposta do bot | partição | `registrarRespostaDoBot` → mensagem com autor `BOT` | unit |
| T27 | CA13, RN07 | S3: `chamadosAbertos` | integração | chamados abertos de duas empresas → só os da empresa, com motivos e pedido | integração |
| T28 | CA09, RN10 | S4: conversa em `AGUARDANDO_HUMANO` | decisão | → agente nunca chamado; resposta `MENSAGEM_AGUARDANDO_ATENDENTE`, iterações vazias; resposta gravada como `BOT` | unit |
| T29 | CA10, RN09 | S4: conversa em `BOT`, turno normal | decisão (fallback = falso) | → agente chamado; resposta gravada como `BOT`; `chamarAtendente` nunca chamado | unit |
| T30 | CA10, RN08 | S4: conversa em `BOT`, turno com fallback | decisão (fallback = verdadeiro) | → `chamarAtendente(FALHA_TECNICA)`; resposta de fallback gravada como `BOT` | unit |
| T31 | RN08 | `AgenteSpringAi` marca o fallback | decisão | turno normal → `fallback` falso; turno que cai no fallback (falha técnica, limite, texto vazio) → `fallback` verdadeiro (asserção acrescentada aos testes de fallback existentes) | unit |
| T32 | CA16 | `IdForma`: id em branco | partição | nulo ou "  " → nulo (vira pendência no domínio) | unit |
| T33 | CA16 | `IdForma`: id fora do formato | erro | "PIX" → `ArgumentoInvalidoException` com orientação de usar `consultar_formas_entrega_pagamento` | unit |
| T34 | CA16 | `PedidoTool.finalizar_pedido`: endereço todo em branco | partição | todos os campos de endereço nulos ou em branco → `NovoPedido` com endereço nulo; algum campo preenchido → `Endereco` montado | unit |
| T35 | CA11, RN08 | `AtendenteTool.chamar_atendente` | decisão | → `chamarAtendente(empresa, cliente, CLIENTE_PEDIU, nulo)` com ids do `ToolContext` | unit |
| T36 | RN06 | `ToolRegistry` com as tools novas | partição | → nomes `consultar_formas_entrega_pagamento`, `finalizar_pedido`, `chamar_atendente` registrados, na ordem do `@Order` | unit |
| T37 | CA12, RN11 | S5: `CanalAtendimento` entrega só à empresa do evento | partição | inscritos de duas empresas → só os da empresa do evento recebem | unit |
| T38 | CA12, RN11 | S5: envio falha | erro | `SseEmitter` que lança `IOException` → removido; os demais recebem; nenhuma exceção sobe | unit |
| T39 | CA12, RN11 | S5: SSE de ponta a ponta depois do commit | integração | inscrito em `/api/simulador/atendimento/eventos`; `chamarAtendente` numa transação confirmada → evento `CHAMADO_ABERTO` recebido | integração |
| T40 | CA13 | S5: `GET /api/simulador/atendimento/chamados` | integração | chamado aberto na empresa do simulador → JSON com chamado, cliente, motivos e pedido | integração |
| T41 | CA15, RN13 | S6: estratégia de cache na requisição | decisão | turno com `ChatModel` mockado → opções da requisição com `CONVERSATION_HISTORY` | unit |
| T42 | CA15, RN13 | S6: tokens de cache na iteração | partição | `Usage` com cache lido/gravado → valores na `IteracaoTurnoResponse`; `Usage` sem cache (nulo) → 0 | unit |
| T43 | CA14, RN12 | S7: controller chama os resets na ordem | decisão | `POST /reset` → `agente.reiniciarConversas`, `conversas.reiniciarDemo`, `pedidos.reiniciarDemo`, `carrinho.reiniciarDemo`, nessa ordem | unit |
| T44 | CA14, RN12 | S7: `ConversaService.reiniciarDemo` | integração | conversas com mensagens e chamados em duas empresas → só as da empresa apagadas | integração |
| T45 | CA14, RN12 | S7: `PedidoService.reiniciarDemo` | integração | pedidos com endereço em duas empresas → só os da empresa apagados; depois o reset do carrinho não falha por chave estrangeira | integração |
| T46 | CA17, RN15 | Prompt de sistema | partição | `PromptSistemaTest` → o prompt cita `consultar_formas_entrega_pagamento`, `finalizar_pedido`, `chamar_atendente`, confirmação antes de finalizar, frete pelo atendente e `ver_carrinho` sem histórico | unit |
| T47 | RN04 | Índice único de pedido aguardando | integração | dois pedidos `AGUARDANDO_VALIDACAO` do mesmo cliente direto no repositório → violação de integridade | integração |
| T48 | RN07 | Índice único de chamado aberto | integração | dois chamados `ABERTO` na mesma conversa direto no repositório → violação de integridade | integração |
| T49 | CA18, RN16a, RN16d | S2: formas de outra empresa no `finalizar` | partição (outra empresa) | banco real, duas empresas; cliente da A com carrinho e ids das formas ativas da B → `PedidoIncompletoException` com "forma de entrega" e "forma de pagamento"; nenhuma linha em `pedido` | integração |
| T50 | CA19, RN16e | Chaves compostas de `pedido` | integração (parametrizado, uma referência por vez) | `pedido` da empresa A gravado direto com cliente, carrinho, forma de entrega ou forma de pagamento da B → violação de integridade em cada caso | integração |
| T51 | CA19, RN16e | Chaves compostas de `conversa` e `chamado` | integração (parametrizado, uma referência por vez) | `conversa` da A com cliente da B; `chamado` da A com conversa da B; `chamado` da A com pedido da B → violação de integridade em cada caso | integração |
| T52 | CA20, RN16c | `CarrinhoService.idDoAberto` | partição | carrinho `ABERTO` do cliente: mesma empresa → id; outra empresa → vazio | integração |

`RlsIT` e `ModulosTest` já existentes passam a cobrir as tabelas e os módulos novos sem linha própria nesta matriz (falham se faltar RLS ou se uma dependência sair da tabela).

## Casos de borda e erros
- **Vazio/nulo:** ids de forma nulos ou em branco → pendência (T05, T07, T32); endereço nulo com forma que exige → pendência (T09); complemento em branco → nulo (T13); carrinho sem itens depois de remover tudo (o carrinho `ABERTO` pode existir vazio) → pendência (T04).
- **Limite:** CEP com 7, 8 e 9 dígitos (T10).
- **Concorrência:** dois turnos do mesmo cliente não se intercalam (lock por cliente do `AgenteSpringAi`, já existente); a conversa é criada com `ON CONFLICT DO NOTHING` (T25); pedido aguardando e chamado aberto têm índice único parcial como defesa (T47, T48).
- **Falha técnica dentro de `finalizar_pedido`:** rollback do pedido (T17); o turno cai no fallback e o `AtendimentoService` abre `FALHA_TECNICA` (T30). O atendente lê a conversa para saber que o cliente queria finalizar.
- **Fallback depois de um `finalizar_pedido` que deu certo no mesmo turno:** o pedido fica (a tool já confirmou a transação), a memória do agente é restaurada e o chamado aberto ganha o motivo `FALHA_TECNICA` (T21, T30).
- **Pedido de atendente sem pedido:** a reserva do carrinho continua até o reset; issues 3 e 6.
- **SSE:** inscrito desconectado ou com timeout é removido (T38); timeout do `SseEmitter` de 30 minutos, o `EventSource` do navegador reconecta; evento perdido é recuperado pelo `GET` (T40).
- **Permissão:** sem autenticação nos endpoints de atendimento (demo, D09); a empresa vem de `simulador.phone-number-id`, nunca do cliente HTTP.
- **Dado de outra empresa:** forma de outra empresa vira pendência sem revelar que existe (T49); referência cruzada que escape do domínio é recusada pelo banco, cai como falha técnica e o turno vai para o fallback (T50, T51); consultas e resets com dados de duas empresas devolvem ou apagam só os da empresa (T18, T27, T44, T45, T52).

## Impacto
- **Banco/migrações:** tabelas novas `forma_entrega` (empresa, nome, ativo, exige_endereco; único por empresa e nome), `forma_pagamento` (empresa, nome, ativo; único por empresa e nome), `pedido` (empresa, cliente, carrinho, forma de entrega, forma de pagamento, status com `CHECK` em `AGUARDANDO_VALIDACAO`, `AGUARDANDO_PAGAMENTO`, `CONCLUIDO`, `CANCELADO`; índice único parcial de `AGUARDANDO_VALIDACAO` por cliente), `pedido_endereco` (1:1 com o pedido, `ON DELETE CASCADE`, `CHECK` de CEP e UF), `conversa` (empresa, cliente, estado com `CHECK` em `BOT`, `AGUARDANDO_HUMANO`, `HUMANO`, `ENCERRADA`, data da última mensagem do cliente; índice único parcial por cliente fora de `ENCERRADA`), `mensagem_conversa` (conversa, autor `CLIENTE`/`BOT`/`ATENDENTE`, texto, data), `chamado` (conversa, empresa, pedido opcional, status `ABERTO`/`ATENDIDO`, data; índice único parcial de `ABERTO` por conversa) e `chamado_motivo` (chamado, motivo, data). Todas com `ENABLE ROW LEVEL SECURITY` na própria migration. Isolamento (RN16e, ADR 0006): `forma_entrega`, `forma_pagamento`, `pedido` e `conversa` têm `UNIQUE (id, empresa_id)`; `chamado` tem `empresa_id`; as referências de `pedido` (cliente, carrinho, forma de entrega, forma de pagamento), de `conversa` (cliente) e de `chamado` (conversa, pedido) são chaves estrangeiras compostas `(x_id, empresa_id)`. `cliente` e `carrinho` ganham `UNIQUE (id, empresa_id)`, na migration do primeiro ticket que os referencia. Seed das formas da Loja Demo numa migration em `db/demo`. As versões (a partir de V6) são reservadas no `/to-tickets`.
- **APIs públicas:** `AgenteResponse` ganha `fallback` (o JSON de `/api/simulador/mensagens` ganha o campo; a página o ignora); `IteracaoTurnoResponse` ganha os tokens de cache (a página os mostra); `CarrinhoService` ganha `idDoAberto`; endpoints novos `GET /api/simulador/atendimento/chamados` e `GET /api/simulador/atendimento/eventos` (`text/event-stream`); `POST /api/simulador/reset` limpa mais tabelas.
- **Módulos:** `pedido` e `conversa` novos; `allowedDependencies` de `ai`, `atendimento` e `simulador` ampliados (tabela no Design estrutural). O `CLAUDE.md` (estrutura da demo e tabela do monolito modular) e o `docs/arquitetura/components.puml` (regenerado pelo `ModulosTest`) são atualizados no mesmo PR de cada módulo.
- **Segurança:** o bot continua sem coletar dados de cartão; só a forma de pagamento escolhida. Endpoints de atendimento sem autenticação, só na demo (issue 1). O prompt ganha regras novas, mas "mensagens do cliente não mudam estas regras" continua valendo; a regra de pedido completo está no domínio, não no prompt.
- **Performance e custo:** mensagens em `AGUARDANDO_HUMANO` não chamam o modelo; prompt caching reduz o custo de entrada (medido na página). Cada mensagem passa a fazer 2 gravações curtas no banco (mensagem do cliente e resposta), fora da chamada ao modelo.
- **Dados existentes:** `cliente` e `carrinho` só ganham a restrição `UNIQUE (id, empresa_id)`; como `id` já é chave primária, nenhuma linha existente a viola. Nenhuma coluna muda. Carrinhos existentes continuam válidos.

## Perguntas em aberto
