# Refatorar o processo de tool calling
Status: aprovada (2026-11-30)

Issue: #13. ADR: [0001](../adr/0001-erro-de-negocio-marcado-no-dominio.md). Glossário: `GLOSSARY.md` (Turno, Erro de negócio, Falha técnica, Fallback).

## Problema e objetivo
Hoje toda exceção lançada por uma tool vira texto para o modelo (`DefaultToolExecutionExceptionProcessor` do Spring AI). Uma falha técnica (banco fora do ar, bug) chega ao modelo com detalhe interno, ele pode repassá-lo ao cliente, o turno segue como se nada tivesse acontecido e a falha só aparece no log em DEBUG. Esta spec separa **erro de negócio** (vai ao modelo, que explica ao cliente) de **falha técnica** (interrompe o turno com fallback e `log.warn`), registra o desfecho de cada tool no `RegistroTurno` para o simulador e simplifica o código do loop.

## Fora do escopo
- Erro estruturado (JSON com código e dados) no lugar da mensagem: fica para depois das evals (#19).
- Memória no banco (#29), custo de tokens (#31), pedido (#30), handoff, webhook (#3).
- Divergência memória x banco depois de uma falha (memória volta ao snapshot, banco não): **aceita**, protegida pela confirmação do pedido (#30) e pela validação do atendente.
- Nome de tool inexistente pedido pelo modelo: continua falha técnica, como hoje (o Spring lança `IllegalStateException` antes de qualquer tool rodar).
- Nova tentativa automática numa falha técnica.

## Fluxos

### Execução de uma tool
```mermaid
flowchart TD
    A[Modelo pede a tool] --> B[ToolCallbackMonitorado chama a tool]
    B --> C{Resultado}
    C -- sucesso --> D[Registro: OK] --> E[Resultado volta ao modelo]
    C -- exceção que implementa ErroDeNegocio --> F[Registro: ERRO_NEGOCIO + mensagem] --> G[Mensagem da exceção volta ao modelo]
    C -- argumento que não converte JacksonException --> H[Registro: ERRO_NEGOCIO + mensagem fixa] --> I[Mensagem fixa volta ao modelo]
    C -- qualquer outra exceção --> J[Registro: FALHA_TECNICA + classe da exceção] --> K[Lança FalhaTecnicaNaToolException]
    K --> L[Turno interrompido: fluxo de falha do turno]
    E --> M[Próxima iteração]
    G --> M
    I --> M
```

### Fim do turno
```mermaid
flowchart TD
    A[Turno começa: snapshot da memória] --> B[Loop de iterações]
    B -- exceção: falha técnica na tool ou falha da API --> F1[log.warn com stack trace<br/>observação: Falha técnica ... ClasseDaExceção]
    B -- terminou --> C{motivoDeFalha da resposta}
    C -- limite de iterações --> F2[observação já registrada pelo advisor]
    C -- limite de tools --> F3[observação: limite de tools]
    C -- texto vazio --> F4[observação: sem texto]
    C -- finish diferente de end_turn --> F5[observação: finish X]
    C -- nenhum --> OK[Resposta ao cliente]
    F1 --> R[Restaura snapshot + fallback ao cliente]
    F2 --> R
    F3 --> R
    F4 --> R
    F5 --> R
```

Tools pedidas numa iteração começam como `NAO_EXECUTADA` e só mudam quando rodam. Assim ficam `NAO_EXECUTADA` as tools cortadas pelo limite de iterações e as que vinham depois de uma falha técnica na mesma iteração.

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class ErroDeNegocio {
        <<interface>>
    }
    class QuantidadeInvalidaException
    class EstoqueInsuficienteException
    class VarianteNaoEncontradaException
    class ItemNaoEstaNoCarrinhoException
    ErroDeNegocio <|.. QuantidadeInvalidaException
    ErroDeNegocio <|.. EstoqueInsuficienteException
    ErroDeNegocio <|.. VarianteNaoEncontradaException
    ErroDeNegocio <|.. ItemNaoEstaNoCarrinhoException
    IllegalArgumentException <|-- QuantidadeInvalidaException
    class ArgumentoInvalidoException
    ErroDeNegocio <|.. ArgumentoInvalidoException
    IdVariante ..> ArgumentoInvalidoException : lança

    class ToolCallback {
        <<interface>>
    }
    class ToolCallbackMonitorado {
        +call(entrada, ctx) String
        +envolver(callbacks)$ ToolCallback[]
    }
    ToolCallback <|.. ToolCallbackMonitorado
    ToolCallbackMonitorado --> ToolCallback : delega
    ToolCallbackMonitorado --> RegistroTurno : registrarExecucao
    ToolCallbackMonitorado ..> FalhaTecnicaNaToolException : lança

    class RegistroTurno {
        +registrarExecucao(nome, status, erro)
    }
    class StatusTool {
        <<enum>>
        OK
        ERRO_NEGOCIO
        FALHA_TECNICA
        NAO_EXECUTADA
    }
    class ToolPedidaResponse {
        nome
        entradaJson
        status
        erro
    }
    ToolPedidaResponse --> StatusTool
    class IdVariante {
        +de(texto)$ UUID
    }
```

### Sequência do fluxo principal (erro de negócio)
```mermaid
sequenceDiagram
    participant Adv as LimiteIteracoesAdvisor
    participant Reg as RegistroTurno
    participant Mgr as ToolCallingManager (Spring)
    participant Mon as ToolCallbackMonitorado
    participant Tool as CarrinhoTool
    Adv->>Reg: concluirIteracao(..., pedidas com NAO_EXECUTADA)
    Mgr->>Mon: call(entrada, ctx)
    Mon->>Tool: call(entrada, ctx)
    Tool-->>Mon: ToolExecutionException(causa EstoqueInsuficienteException)
    Mon->>Reg: registrarExecucao("adicionar_ao_carrinho", ERRO_NEGOCIO, mensagem)
    Mon-->>Mgr: mensagem
    Mgr-->>Adv: tool_result com a mensagem, próxima iteração
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `comum.ErroDeNegocio` | Marca a exceção que o cliente deve entender (ADR 0001). | módulo `comum` | nova |
| `carrinho.QuantidadeInvalidaException` | Quantidade nula ou menor que 1; estende `IllegalArgumentException`. | domínio | nova |
| `EstoqueInsuficienteException`, `VarianteNaoEncontradaException`, `ItemNaoEstaNoCarrinhoException` | Passam a implementar `ErroDeNegocio`; as duas últimas sem id na mensagem. | domínio | existente |
| `ai.ToolCallbackMonitorado` (package-private) | Envolve um `ToolCallback`: classifica o desfecho, registra no `RegistroTurno` e devolve a mensagem ou lança a falha técnica. | ai | nova |
| `ai.FalhaTecnicaNaToolException` (package-private) | Leva a falha técnica para fora do `ToolCallingManager` (não é `ToolExecutionException`, então o processor do Spring não a converte em texto). | ai | nova |
| `ai.StatusTool` | Desfecho de uma tool pedida. | ai (API) | nova |
| `ai.ToolPedidaResponse` | Ganha `status` e `erro`. | ai (API) | existente |
| `ai.RegistroTurno` | Ganha `registrarExecucao`, que atualiza a primeira tool `NAO_EXECUTADA` com aquele nome na iteração atual. | ai | existente |
| `ai.LimiteIteracoesAdvisor` | Registra as tools pedidas como `NAO_EXECUTADA`. | ai | existente |
| `ai.AgenteSpringAi` | Envolve os callbacks com `ToolCallbackMonitorado`; junta as checagens de fim de turno em `motivoDeFalha`; observação de falha só com a classe. | ai | existente |
| `ai.ToolRegistry` | Junta os callbacks com um único `ToolCallbacks.from(...)`, que já recusa duplicados. | ai | existente |
| `ai.tools.IdVariante` | Converte o texto do modelo em UUID; texto que não é UUID lança `ArgumentoInvalidoException` (assunto do `ai`, não do `produto`). | ai/tools | nova (sai de `ProdutoTool`) |
| `ai.tools.ArgumentoInvalidoException` | Argumento do modelo que a tool não consegue traduzir; implementa `ErroDeNegocio` e pode citar nomes de tool. | ai/tools | nova |
| `CarrinhoService` | `adicionar` passa a receber `Integer` e lança `QuantidadeInvalidaException` para nulo ou menor que 1 (como `remover` para menor que 1). | domínio | existente |
| `CarrinhoTool` | Deixa de validar a quantidade: só repassa ao serviço. | ai/tools | existente |
| `static/index.html` | Mostra um selo com o status de cada tool e o `erro`. | simulador | existente |

### Patterns
#### Pattern proposto: Decorator (`ToolCallbackMonitorado`)
- **Problema concreto:** RN05 (status por tool) precisa de um ponto que veja cada execução **e** o `RegistroTurno` do turno. O processor de exceções do Spring é um bean único, sem acesso ao `ToolContext`, e não vê os sucessos; o advisor só vê o texto do tool_result, que não diz se foi erro.
- **Caso que quebra a solução simples:** `consultar_estoque` com sucesso e `adicionar_ao_carrinho` com estoque insuficiente na mesma iteração: pelo texto do tool_result não há como marcar um como `OK` e o outro como `ERRO_NEGOCIO`.

| Critério | Solução simples (processor customizado) | Com o pattern (decorator) |
|---|---|---|
| Esboço | `class Processor implements ToolExecutionExceptionProcessor { process(ex) { if (ex.getCause() instanceof ErroDeNegocio) return msg; throw ...; } }` | `class ToolCallbackMonitorado implements ToolCallback { call(in, ctx) { try { r = alvo.call(in, ctx); registro(ctx).ok(); return r; } catch (ToolExecutionException e) { ... } } }` |
| Nº de classes/interfaces | 1 + bean de configuração | 1 |
| Facilidade de testar | classificação testável; registro não tem onde acontecer | classificação e registro pela seam S1 |
| Custo de mudar depois | baixo | baixo |
| O que piora | não atende RN05 | mais uma camada em volta de cada tool |

- **Recomendação:** decorator, porque é o único ponto com o resultado da tool e o `ToolContext` ao mesmo tempo.
- **Aprovado pelo humano?** sim (grill, Q9)

### Dependências novas
Nenhuma. `JacksonException` vem do Jackson que o Spring AI já traz.

### Reuso
- `RegistroTurno`, `LimiteIteracoesAdvisor`, o `catch` e a restauração do snapshot em `AgenteSpringAi.executarTurno` (a falha técnica só precisa chegar até eles).
- `ToolCallbacks.from(...)` do Spring AI para a checagem de duplicados.
- Fixtures `CatalogoTeste` e `CarrinhoTeste` nos testes.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D1 | Como reconhecer erro de negócio | interface marcadora no `comum`; lista no `ai`; classe base | interface `ErroDeNegocio` no módulo `comum` | ver [ADR 0001](../adr/0001-erro-de-negocio-marcado-no-dominio.md) | caro |
| D2 | Entrada inválida do modelo (quantidade, id que não é UUID, argumento que não converte) | erro de negócio; falha técnica | erro de negócio | o modelo consegue se corrigir na próxima iteração | sim |
| D3 | Falha técnica | fallback; nova tentativa; repassar ao modelo | turno interrompido, snapshot restaurado, fallback, `log.warn` | não expor detalhe interno e não fingir que deu certo | sim |
| D4 | Formato do erro de negócio | texto; JSON estruturado | texto (mensagem da exceção) | a mensagem já carrega o dado útil; sem evals não há como medir ganho | sim |
| D5 | O que o registro guarda por tool | status + erro; também o resultado de sucesso | status + erro | o resultado de sucesso é grande e já está no banco e no painel de estado | sim |
| D6 | Onde fica o decorator | no `ToolRegistry`; no `AgenteSpringAi` | `AgenteSpringAi` envolve `tools.callbacks()` | a classificação e a reação a ela (interromper, restaurar o snapshot, fallback) são a mesma política do turno, que mora no `AgenteSpringAi`; o `ToolRegistry` continua sendo só o catálogo. Consequência: os testes de caracterização seguem medindo o contrato cru da tool, que não muda. Se surgir um 2º consumidor das tools, mover o envolvimento para o registry é barato | sim |
| D7 | `RegistroTurno` no `toolContext` | tirar; manter | manter | o decorator lê o registro dali (revoga a Q8a do grill) | sim |
| D8 | Mensagens de erro de negócio | com id; sem id | sem id, sem citar nomes de tool no domínio | o prompt proíbe mostrar ids; o domínio não conhece o `ai` | sim |
| D9 | Detalhe técnico na tela do simulador | mensagem completa; só a classe | só a classe, também para falha da API | uma regra só: detalhe técnico fica no log | sim |
| D11 | Onde validar quantidade nula | na `CarrinhoTool`; no `CarrinhoService` | no `CarrinhoService` | é regra do carrinho; a tool só traduz a entrada do modelo (nenhuma regra de negócio nas tools) | sim |
| D12 | Exceção do `IdVariante` para texto que não é UUID | `VarianteNaoEncontradaException` (produto); exceção própria do `ai` | `ArgumentoInvalidoException` no `ai/tools` | argumento malformado é assunto do `ai`; quem diz que uma variante não existe é o `produto` | sim |
| D10 | Duplicado no `ToolRegistry` | `HashSet` manual; `ToolCallbacks.from` | `ToolCallbacks.from` (lança `IllegalArgumentException`) | menos código; o `ToolRegistryTest` muda o tipo esperado, com OK do humano | sim |

## Regras de negócio
- RN01: Exceção de tool que implementa `ErroDeNegocio` volta ao modelo como texto, com a mensagem da exceção, e o turno continua.
- RN02: Argumento que o Spring não consegue converter (JSON malformado ou tipo errado) volta ao modelo como `Os argumentos de <tool> são inválidos. Confira o formato e tente de novo.`, e o turno continua.
- RN03: Qualquer outra exceção de tool (inclusive `IllegalArgumentException` sem o marcador) é falha técnica: o modelo não recebe nada, o turno é interrompido, a memória volta ao snapshot, o cliente recebe o fallback e o log recebe um `warn` com o nome da tool e a stack trace.
- RN04: Quantidade nula (em `adicionar`) ou menor que 1 (em `adicionar` e `remover`) lança `QuantidadeInvalidaException` (estende `IllegalArgumentException`, implementa `ErroDeNegocio`) no `CarrinhoService`. A `CarrinhoTool` não valida.
- RN09: `varianteId` que não é UUID lança `ArgumentoInvalidoException` com `varianteId inválido. Use um id retornado por consultar_produto.`; um UUID válido que não existe segue para o `produto` (RN06).
- RN05: Cada tool pedida aparece na iteração com um status: `OK`, `ERRO_NEGOCIO` (com a mensagem em `erro`), `FALHA_TECNICA` (com o nome simples da classe em `erro`) ou `NAO_EXECUTADA`.
- RN06: Mensagens das exceções de domínio não têm id: `Variante não encontrada.` e `Este item não está no carrinho.`.
- RN07: A observação de uma falha técnica (na tool ou na chamada à API) é `Falha técnica na tool <nome>: <Classe>` ou `Falha técnica: <Classe>`, sem a mensagem da exceção.
- RN08: As checagens de fim de turno mantêm as mesmas observações e desfechos de hoje.

## Critérios de aceite (testáveis)
- CA01: Dado o estoque de 12 da Preta M, quando o modelo pede `adicionar_ao_carrinho` com 13, então o tool_result da 2ª chamada traz a mensagem de estoque insuficiente, a resposta ao cliente é o texto da 2ª chamada e a tool aparece como `ERRO_NEGOCIO` com a mensagem.
- CA02: Dado um argumento `quantidade: "dois"`, quando a tool é pedida, então o modelo recebe a mensagem fixa de argumentos inválidos, o estoque não é tocado e a tool aparece como `ERRO_NEGOCIO`.
- CA03: Dado que a tool lança uma exceção sem `ErroDeNegocio`, quando ela é pedida, então o modelo é chamado uma única vez, o cliente recebe o fallback, a memória fica igual à de antes do turno e a tool aparece como `FALHA_TECNICA` com o nome da classe, sem a mensagem.
- CA04: Dado que a tool lança `IllegalArgumentException` sem o marcador, quando ela é pedida, então o desfecho é o de CA03.
- CA05: `CarrinhoService.adicionar` com quantidade nula lança `QuantidadeInvalidaException` sem tocar no estoque (pelo agente, a tool aparece como `ERRO_NEGOCIO` pelo mesmo caminho de CA01).
- CA14: `varianteId` `P001` ou vazio responde `varianteId inválido. Use um id retornado por consultar_produto.`.
- CA06: Dado que o modelo pede duas tools na mesma iteração e a 1ª tem falha técnica, então a 2ª aparece como `NAO_EXECUTADA`.
- CA07: Dado que o turno bate no limite de iterações com tools pedidas, então essas tools aparecem como `NAO_EXECUTADA`.
- CA08: Dado uma tool que roda com sucesso, então ela aparece como `OK` sem `erro`.
- CA09: Dado que a chamada à API falha, então a observação é `Falha técnica: <Classe>`, sem a mensagem.
- CA10: Variante inexistente responde `Variante não encontrada.`; item fora do carrinho responde `Este item não está no carrinho.`.
- CA11: `CarrinhoService.adicionar` com quantidade 0 lança `QuantidadeInvalidaException`.
- CA12: Duas tools com o mesmo nome fazem o `ToolRegistry` lançar `IllegalArgumentException`.
- CA13: O módulo `comum` não depende de nenhum outro; `produto`, `carrinho` e `ai` podem depender dele (`ModulosTest` existente).

## Matriz de testes
Seams confirmadas: **S1** `AgenteSpringAi.responder` (o `ChatModel` mockado, tools reais com `CatalogoTeste`/`CarrinhoTeste`); **S2** `ToolRegistry`; **S3** `CarrinhoService`/`ProdutoService`; **S4** `ModulosTest`.

| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA01, RN01, RN05 | exceção com `ErroDeNegocio` (S1) | partição / erro | quantidade 13 com estoque 12 → tool_result com "Estoque insuficiente…", resposta = 2º texto, status `ERRO_NEGOCIO` + mensagem | unit |
| T02 | CA02, RN02 | argumento que não converte (S1) | partição / erro | `quantidade: "dois"` → tool_result = mensagem fixa, `baixarEstoque` nunca chamado, `ERRO_NEGOCIO` | unit |
| T03 | CA03, RN03, RN05 | exceção sem marcador (S1) | partição / erro | o spy de `produtos` lança `RuntimeException` → 1 chamada ao modelo, fallback, memória = snapshot, `FALHA_TECNICA` + nome da classe, sem a mensagem | unit |
| T04 | CA04, RN03 | `IllegalArgumentException` sem marcador é falha técnica (S1) | decisão | o spy lança `IllegalArgumentException("x")` → desfecho de T03 | unit |
| T05 | CA05, RN04 | quantidade nula no serviço (S3) | partição (nulo) | `adicionar(..., null)` → `QuantidadeInvalidaException`, `baixarEstoque` nunca chamado | unit |
| T06 | CA06, RN05 | falha na 1ª de duas tools da mesma iteração (S1) | estado | 2 tool calls, a 1ª com falha técnica → 2ª `NAO_EXECUTADA` | unit |
| T07 | CA07, RN05 | tools cortadas pelo limite de iterações (S1) | limite / estado | o teste existente `paraNoLimiteDeIteracoesComFallback` passa a conferir `NAO_EXECUTADA` | unit |
| T08 | CA08, RN05 | sucesso (S1) | partição | o teste existente `toolSeguidaDeTextoRetornaTextoEIteracoes` passa a conferir `OK` e `erro` nulo | unit |
| T09 | CA09, RN07 | falha da chamada à API (S1) | erro | `chatModel.call` lança `RuntimeException("segredo")` → observação `Falha técnica: RuntimeException`, sem "segredo" | unit |
| T10 | CA10, RN06 | mensagem de variante inexistente (S3) | regra | `ProdutoServiceTest:169` e `CarrinhoServiceTest:168` passam a esperar `Variante não encontrada.` | unit |
| T11 | CA10, RN06 | mensagem de item fora do carrinho (S3) | regra | `CarrinhoServiceTest:129` e `:147` passam a esperar `Este item não está no carrinho.` | unit |
| T12 | CA11, RN04 | quantidade 0 no serviço (S3) | limite (0) | `CarrinhoServiceTest:88-89` passa a esperar `QuantidadeInvalidaException` | unit |
| T13 | CA12 | nome duplicado (S2) | erro | `ToolRegistryTest:64-65` passa a esperar `IllegalArgumentException` com a mensagem do Spring | unit |
| T14 | CA13 | dependências do módulo `comum` (S4) | configuração | `ModulosTest` existente passa com o `comum` declarado | unit |
| T15 | CA14, RN09 | `varianteId` que não é UUID | partição (inválido, vazio) | `CaracterizacaoToolsTest:198, 201` passam a esperar `varianteId inválido. Use um id retornado por consultar_produto.` | unit |

Rede de regressão sem linha nova (RN08 e simplificações): `limiteDeToolsRetornaFallback`, `textoEmBrancoRetornaFallbackSemSujarMemoria`, `maxTokensRetornaFallbackSemSujarMemoria`, `limiteDeToolsSomandoRodadasRetornaFallback`, `turnoComFalhaNaoAlteraMemoria`, `deveEntregarEmpresaECliente_noToolContextDaTool` e os `CaracterizacaoToolsTest` de id inválido (cobrem o `IdVariante`).

Testes existentes que mudam (asserção trocada, não enfraquecida):
- `CaracterizacaoToolsTest:198, 201`: T15 (RN09). `CaracterizacaoToolsTest:210, 218`: mensagens sem id (RN06).
- `CarrinhoServiceTest:89, 98, 129, 147, 168`, `ProdutoServiceTest:169`: T10, T11, T12.
- `ToolRegistryTest:64-65`: T13.
- `ToolsAgenteTest:87`: a validação sai da tool (D11); a mensagem esperada passa de `Parâmetro obrigatório ausente: quantidade.` para `Quantidade deve ser maior que zero.`. `ToolsAgenteTest:79` continua passando sem mudança.

Verificação manual (sem teste automatizado, página JS): o simulador mostra o selo de status e o `erro` de cada tool.

## Casos de borda e erros
- **Nulo:** quantidade ausente → `QuantidadeInvalidaException` no serviço (T05).
- **Zero / limite:** quantidade 0 → `QuantidadeInvalidaException` no serviço (T12); quantidade 1 continua válida (testes existentes).
- **Vazio:** `varianteId: ""` → `ArgumentoInvalidoException` (T15).
- **Duas tools com o mesmo nome na mesma iteração:** `registrarExecucao` atualiza a primeira `NAO_EXECUTADA` com aquele nome, então cada execução marca uma chamada diferente, na ordem pedida (o Spring executa as tools em sequência, na ordem das tool calls).
- **Falha técnica no meio de várias tools:** as seguintes ficam `NAO_EXECUTADA` (T06). Uma tool de escrita que rodou antes da falha deixa o banco alterado e a memória restaurada: divergência aceita (fora do escopo).
- **`ContextoTool` sem empresa ou cliente** (`IllegalStateException`): falha técnica, mesmo caminho de T03.
- **Concorrência:** sem mudança; o `RegistroTurno` continua sendo um por turno, sob o lock do cliente.
- **Timeout da API:** cai em T09.

## Impacto
- **Banco/migrações:** nenhuma.
- **Módulos:** módulo novo `comum` (`allowedDependencies = {}`); `produto`, `carrinho` e `ai` ganham `comum` no `allowedDependencies`. Atualizar a tabela de módulos do CLAUDE.md e regenerar `docs/arquitetura/components.puml` (o `ModulosTest` faz isso).
- **APIs públicas:** `CarrinhoService.adicionar` passa a receber `Integer` na quantidade. `ToolPedidaResponse` ganha `status` e `erro`, e o JSON de `/api/simulador/mensagens` muda junto (só a página da demo consome). Mensagens de `VarianteNaoEncontradaException` e `ItemNaoEstaNoCarrinhoException` mudam.
- **Segurança:** detalhe técnico deixa de chegar ao modelo e à tela; fica só no log.
- **Performance:** uma chamada de método a mais por tool; desprezível.
- **Documentação:** CLAUDE.md: estrutura do `ai`, tabela de módulos e "Como criar uma tool" com duas regras novas: "exceção que o cliente deve entender implementa `ErroDeNegocio`" e "a tool só traduz a entrada do modelo (ex.: texto → UUID, com `ArgumentoInvalidoException`); validação de negócio fica no serviço do domínio". `GLOSSARY.md` e ADR 0001 vão no mesmo PR.

## Perguntas em aberto
