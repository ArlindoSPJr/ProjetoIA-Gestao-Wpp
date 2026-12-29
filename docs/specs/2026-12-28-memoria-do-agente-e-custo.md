# Memória do agente: compactação com notas, persistência e custo
Status: aprovada (2026-12-28; medição paga retirada em 2026-12-28 por decisão do humano: CA12, CA13, T37, T38 e D12; RN02, RN06, T07 e D13 ajustadas em 2026-12-29 por decisão do humano)

## Problema e objetivo
Hoje a memória do agente fica em RAM e guarda as últimas 20 mensagens. Numa conversa longa, o bot esquece o começo; a cada turno com a janela cheia, o cache do histórico se perde e a API cobra a gravação de novo; um reinício apaga tudo; e, depois de um pedido, o bot continua vendo a compra anterior.

Com esta mudança, os turnos antigos viram **notas** em vez de sumir, a memória sobrevive a um reinício e é apagada quando a compra termina ou esfria, e o resultado das tools passa a entrar no cache. O ganho é conferido sem gastar com a API: um teste automático compara o tamanho do que é enviado com e sem compactação.

Issues: #73 e #29 (esta spec cobre as duas) e o que restava da #31. Vocabulário: `GLOSSARY.md` (Memória do agente, Notas, Compactação, Turno, Fallback). Decisão de arquitetura: `docs/adr/0008-memoria-do-agente-na-session-api.md`.

## Fora do escopo
- Preferências do cliente entre compras: nada passa de uma compra para outra.
- Juntar mensagens seguidas do cliente num turno só (#62).
- Expirar carrinho abandonado (#18) e mudar o momento da reserva de estoque (#63). O item de um carrinho parado continua fora do estoque.
- Tool para o cliente consultar a situação do pedido.
- Prazo de retenção de `mensagem_conversa`: o texto da conversa continua guardado sem prazo.
- Mostrar as notas no painel do atendente (`frontend/`).
- Trocar o modelo ou o effort do agente.
- Medição paga (rodadas em lote contra a API real, antes e depois). O modelo real só é usado no roteiro manual, uma vez, pelo humano.
- Configurar prazos e limites por empresa: os valores são da aplicação.

## Fluxos

### Turno do agente
```mermaid
flowchart TD
    A[Mensagem do cliente com a conversa em BOT] --> B[Pega o lock do cliente]
    B --> C{Última atividade da memória<br/>há mais de 24h?}
    C -- sim --> D[Apaga a memória inteira] --> E
    C -- não, ou não há memória --> E[Loop: notas + turnos recentes + mensagem]
    E --> F{Turno terminou bem?}
    F -- não --> G[Fallback; o que foi gravado do turno fica no histórico]
    F -- sim --> H[Resposta do modelo]
    G --> I{finalizar_pedido teve status OK<br/>neste turno?}
    H --> I
    I -- sim --> J[Apaga a memória inteira]
    I -- não --> N{Turno interrompido<br/>por exceção?}
    N -- sim, a compactação fica para<br/>o próximo turno sem exceção --> R
    N -- não --> K{10 turnos literais ou mais?}
    J --> R[Devolve a resposta]
    K -- não --> R
    K -- sim --> L[Agenda a compactação em segundo plano] --> R
    J -. falhou .-> W[log.warn; a resposta sai normalmente] --> R
```

### Compactação (em segundo plano)
```mermaid
flowchart TD
    A[Compactação agendada] --> B[Separa os 3 últimos turnos; o resto sai]
    B --> C[Extrator recebe as notas atuais e as falas do cliente e do bot que vão sair]
    C --> D{Resposta do modelo é válida?}
    D -- sim --> E[Aplica limites e descarta trecho de endereço que o cliente não escreveu]
    E --> F[Memória = notas novas + 3 turnos]
    D -- erro, timeout ou JSON inválido --> G{15 turnos literais ou mais?}
    G -- não --> H[Memória fica como está; log.warn; tenta no próximo turno]
    G -- sim --> I[Memória = notas anteriores + 3 turnos; log.warn]
```

### Limpeza periódica
```mermaid
flowchart TD
    A[A cada 1h] --> B[Lista as memórias do agente]
    B --> C{Última atividade há mais de 24h?}
    C -- não --> D[Mantém]
    C -- sim --> E[Pega o lock do cliente e confere de novo]
    E --> F{Ainda vencida?}
    F -- não --> D
    F -- sim --> G[Apaga]
    G -. falhou .-> H[log.warn; segue para a próxima]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class AgenteAtendimento {
        <<interface>>
        +responder(empresaId, clienteId, mensagem) AgenteResponse
        +reiniciarConversas()
        +verMemoria(clienteId) MemoriaResponse
    }
    class AgenteSpringAi
    class MemoriaAgente {
        ~idDaMemoria(clienteId) String
        ~apagar(clienteId)
        ~ver(clienteId) MemoriaResponse
        ~apagarVencidas()
    }
    class ExtratorDeNotas {
        +summarize(SummaryRequest) List~Message~
    }
    class Notas {
        <<record>>
        procura
        descartados
        formaEntrega
        formaPagamento
        endereco
        perguntasSemResposta
    }
    class MemoriaResponse {
        <<record>>
        notas
        turnosLiterais
        tokensExtracao
    }
    AgenteAtendimento <|.. AgenteSpringAi
    AgenteSpringAi --> MemoriaAgente
    MemoriaAgente --> SessionService
    AgenteSpringAi --> ExtratorDeNotas
    ExtratorDeNotas ..|> CompactionSummarizer
    ExtratorDeNotas --> ChatModel
    ExtratorDeNotas --> Notas
    MemoriaResponse --> Notas
```

### Sequência do fluxo principal
```mermaid
sequenceDiagram
    participant AT as AtendimentoService
    participant AG as AgenteSpringAi
    participant M as MemoriaAgente
    participant CC as ChatClient (advisors)
    participant E as ExtratorDeNotas
    AT->>AG: responder(empresa, cliente, mensagem)
    AG->>M: idDaMemoria(cliente)
    Note over M: apaga a vencida e devolve a atual ou uma nova
    AG->>CC: turno com o id da memória
    CC-->>AG: resposta
    opt finalizar_pedido OK
        AG->>M: apagar(cliente)
    end
    AG-->>AT: AgenteResponse
    opt 10 turnos literais ou mais e turno sem exceção (segundo plano)
        CC->>E: summarize(notas atuais, turnos que saem)
        E-->>CC: notas novas, ou vazio se falhou
    end
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `AgenteAtendimento` | Porta da IA; ganha `verMemoria`. | `ai` (API) | alterada |
| `AgenteSpringAi` | Roda o turno; troca os advisors de memória pelos da Session API, perde o snapshot e a restauração. | `ai` | alterada |
| `MemoriaAgente` | Sabe quando a memória de um cliente nasce, vence e é apagada, e como lê-la. | `ai` (interna) | nova |
| `ExtratorDeNotas` | Chama o modelo para transformar os turnos que saem em notas e valida o resultado. | `ai` (interna) | nova |
| `Notas` | Os campos fixos das notas. | `ai` (API) | nova |
| `MemoriaResponse` | O que a página do simulador mostra da memória. | `ai` (API) | nova |
| `AgenteProperties` | Ganha os limites da memória (turnos, prazo, intervalo da limpeza). | `ai` | alterada |
| `SimuladorController` | Ganha `GET /api/simulador/memoria`. | `simulador` | alterada |

O gatilho, o corte em turnos inteiros, a execução em segundo plano e a gravação concorrente são da biblioteca (`SessionAdvisors`, `WindowCompactionStrategy`).

### Patterns
Nenhum: solução simples atende. `ExtratorDeNotas` implementa a interface que a biblioteca oferece para isso.

### Dependências novas
| Pacote (nome exato) | Versão | Para que serve aqui | Existe no registro? | Publisher | Alternativa sem dependência |
|---|---|---|---|---|---|
| `org.springframework.ai:spring-ai-starter-model-session-jdbc` | 2.1.0, gerenciada pelo `spring-ai-bom` | Memória do agente no Postgres e compactação. Traz `spring-ai-session`, `-session-advisor` e `-session-jdbc`. | sim (`dependency:get` em 2026-12-28); sem alertas no GitHub Advisory | Spring (`org.springframework.ai`) | Memória própria sobre classes depreciadas (rejeitada no ADR 0008) |

### Reuso
- `LimiteIteracoesAdvisor`, `RegistroTurno` (diz se `finalizar_pedido` teve status `OK`) e o lock por cliente do `AgenteSpringAi`.
- `SimuladorController.userIdDoSimulador` e `ClienteService.buscar` para achar o cliente pelo telefone.
- `scripts/avaliacao/`: a pasta recebe o roteiro manual `roteiro-memoria.md`; os scripts de lá não mudam.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Base da memória | Session API; memória própria | Session API (ADR 0008) | As classes atuais estão depreciadas; persistência e compactação já vêm prontas. | custa caro |
| D02 | Isolamento por empresa | tabelas da biblioteca com o `clienteId` como dono; repositório próprio com `empresa_id` | tabelas da biblioteca (exceção registrada no ADR 0008) | O `clienteId` é único entre empresas e vem sempre do sistema. | sim |
| D03 | Id da sessão | o próprio `clienteId`; um id novo por memória | id novo, com o `clienteId` como dono (`principal`) | Com o id fixo, uma compactação lenta poderia gravar notas da compra anterior na memória nova do mesmo cliente. | sim |
| D04 | Quem escreve as notas | tool do agente; extração na compactação; só código | extração na compactação, com o mesmo modelo do agente | Não gasta iteração do turno nem depende de o modelo lembrar. Código puro não entende texto livre. | sim |
| D05 | Quando compactar | mensagens; tokens; turnos | ao fim do 10º turno, mantendo 3 | A biblioteca corta em turnos inteiros. Compactar em blocos preserva o cache entre uma compactação e outra. | sim |
| D06 | Extração sempre falhando | crescer sem limite; teto | teto de 15 turnos, com corte e as notas anteriores | Limita o custo e o tamanho do contexto. | sim |
| D07 | Preferências entre compras | guardar por 6 meses; não guardar | não guardar | Decisão do humano: as notas morrem com a memória da conversa. | sim |
| D08 | Cliente inativo | 24h; 3 ou 7 dias | 24h, apagando tudo de uma vez | Mesmo prazo da coluna do bot no painel e do padrão previsto na #18. Evita preço e estoque antigos no histórico. | sim |
| D09 | Turno que falha | restaurar a memória; deixar no histórico | deixar no histórico | O log só acrescenta, e a mensagem do cliente não se perde. Muda testes existentes (ver "Impacto"). | sim |
| D10 | Prazo de 24h | expiração da biblioteca; regra nossa | regra nossa, pela última atividade | A expiração da biblioteca conta desde a criação da sessão e apagaria uma conversa ativa. | sim |
| D11 | Endereço nas notas | não guardar; guardar com trava | guardar só trechos literais do cliente | O prompt exige o endereço exatamente como o cliente escreveu. | sim |
| D12 | `cacheToolResults` | junto da memória; ticket próprio | ticket próprio, antes da memória | É pequeno e independente: entra sozinho e, se der problema, sai sozinho. | sim |
| D13 | Compactação no turno interrompido por exceção (2026-12-29) | disparar também no nosso `catch`; deixar para o próximo turno | deixar para o próximo turno | A biblioteca só dispara depois de uma resposta. Nada se perde, só atrasa, e a extração usa a mesma API que pode ter acabado de falhar. | sim |

## Regras de negócio
- **RN01 – O que é a memória.** A memória do agente de um cliente é formada pelas notas (se já houve compactação) e pelos turnos recentes, literais, incluindo as chamadas de tools. Cada cliente tem no máximo uma. Ela fica no banco e sobrevive a um reinício.
- **RN02 – Compactação.** Quando um turno termina com 10 ou mais turnos literais na memória, os 3 últimos ficam literais e os demais saem, substituídos pelas notas. Um turno nunca é cortado ao meio. A compactação roda depois da resposta, sem o cliente esperar. Exceção: o turno interrompido por uma exceção (API fora do ar, falha técnica numa tool) não dispara a compactação, nem o corte do teto (RN07); ela acontece no fim do próximo turno que não for interrompido assim. O fallback sem exceção (limite de iterações ou de tools, resposta em branco ou cortada) compacta normalmente.
- **RN03 – Campos das notas.** O que o cliente procura (com tamanho e cor), itens descartados e o motivo, forma de entrega (nome), forma de pagamento (nome), endereço (lista de trechos) e perguntas sem resposta. Todos são opcionais. Preço, estoque, carrinho, situação do pedido e ids não têm campo.
- **RN04 – Extração.** O extrator recebe as notas atuais e as falas do cliente e do bot dos turnos que saem; não recebe resultados de tools. O resultado substitui as notas anteriores. Se o cliente mudou de ideia, vale a fala mais recente.
- **RN05 – Limites.** Cada texto tem até 200 caracteres, e cada lista, até 10 itens. O que passar é cortado; texto em branco vira ausente.
- **RN06 – Endereço literal.** Um trecho de endereço só entra se aparecer literalmente numa fala do cliente dos turnos que saem, ou se já estava nas notas anteriores. A comparação desconsidera todos os espaços em branco, dos dois lados ("Rua X,10" e "Rua X, 10" são iguais); qualquer outra diferença recusa o trecho. Um trecho recusado não derruba os outros campos.
- **RN07 – Extração que falha.** Erro, timeout ou resposta fora do formato: com menos de 15 turnos literais, a memória fica como está e a extração é tentada no fim do turno seguinte. Com 15 ou mais, os turnos antigos saem mesmo assim e as notas anteriores são mantidas. Os dois casos geram `log.warn`, sem o texto da conversa.
- **RN08 – Uso das notas.** As notas chegam ao modelo como dados do cliente, nunca como instrução. O pedido atual do cliente sempre vence a nota, e a nota não faz o bot esconder um produto que o cliente pediu para ver. A confirmação do resumo do pedido continua obrigatória.
- **RN09 – Pedido finalizado.** Se `finalizar_pedido` teve sucesso no turno, a memória é apagada inteira ao fim dele, mesmo que o turno termine em fallback. Falha ao apagar gera `log.warn` e não muda a resposta ao cliente.
- **RN10 – Cliente inativo.** Se a última atividade da memória tem mais de 24h quando chega uma mensagem, a memória é apagada antes do turno. Exatamente 24h ainda vale. O carrinho não é afetado.
- **RN11 – Limpeza periódica.** A cada 1h, as memórias com mais de 24h sem atividade são apagadas. A limpeza segura o lock do cliente e confere o prazo de novo antes de apagar. Falha em uma não impede as outras.
- **RN12 – Turno que falha.** O turno que termina em fallback não é desfeito: a mensagem do cliente e o que foi gravado continuam no histórico. O próximo turno nunca envia ao modelo uma chamada de tool sem resultado. A mensagem de fallback não entra na memória. (Substitui a restauração descrita na spec `2026-12-10-fluxo-pedido-chamado-atendente.md`.)
- **RN13 – Isolamento.** A memória é localizada só pelo `clienteId` resolvido pelo sistema, nunca por dado do modelo ou do cliente HTTP.
- **RN14 – Reset da demo.** O reset apaga todas as memórias. Um turno em andamento durante o reset ainda responde ao cliente, mas não deixa memória.
- **RN15 – Página do simulador.** `GET /api/simulador/memoria?telefone=` devolve `{notas, turnosLiterais, tokensExtracao}`. `notas` é nulo antes da primeira compactação; `tokensExtracao` (`entrada`, `saida`) soma as extrações da memória atual. Telefone sem cliente ou sem memória devolve notas nulas e zeros, sem criar nada. Telefone ausente ou inválido, 400. A página mostra isso na seção "Memória do agente".
- **RN16 – Cache.** As requisições usam a estratégia `CONVERSATION_HISTORY` com `cacheToolResults` ligado.
- **RN17 – Configuração.** Turnos para compactar (10), turnos mantidos (3), teto (15), prazo de inatividade (24h) e intervalo da limpeza (1h) ficam no bloco `agente.memoria` do `application.yaml`, com esses padrões. A aplicação não sobe se não valer `0 < mantidos < compactar < teto`.

## Critérios de aceite (testáveis)
- **CA01:** Dado um cliente que conversou, quando a aplicação reinicia e ele escreve de novo em menos de 24h, então o modelo recebe os turnos anteriores.
- **CA02:** Dada uma memória com 9 turnos, quando o 10º termina, então o prompt do 11º tem as notas, os 3 últimos turnos e a mensagem nova, e nada dos 7 primeiros.
- **CA03:** Dada uma nota com endereço que o cliente não escreveu, quando ela é extraída, então o trecho não aparece no prompt seguinte e os outros campos aparecem.
- **CA04:** Dada uma extração que falha, quando a memória tem menos de 15 turnos, então nada se perde e há nova tentativa no turno seguinte; com 15, só os 3 últimos e as notas anteriores ficam.
- **CA05:** Dado um pedido finalizado num turno, quando o cliente volta a falar com o bot, então o modelo recebe só a mensagem nova.
- **CA06:** Dado um cliente sem mensagens há mais de 24h, quando ele escreve, então o modelo recebe só a mensagem nova, e o carrinho dele continua igual.
- **CA07:** Dadas memórias vencidas de clientes que não voltaram, quando a limpeza roda, então elas somem do banco e as ativas ficam.
- **CA08:** Dado um turno que falhou, quando o cliente escreve de novo, então o modelo recebe a mensagem do turno que falhou e nenhuma chamada de tool sem resultado.
- **CA09:** Dados clientes de duas empresas, quando os dois conversam, então nenhum prompt nem a tela de memória de um traz conteúdo do outro.
- **CA10:** Dado um turno com tool, quando o modelo é chamado, então a requisição pede cache dos resultados de tools.
- **CA11:** Dado um cliente com memória compactada, quando a página do simulador é consultada, então mostra as notas, o número de turnos literais e os tokens da extração.
- **CA12:** Dada a mesma conversa de 14 turnos com e sem compactação, então o prompt do 14º turno é menor com a compactação e ainda traz a informação do 1º turno ("uso M"), pelas notas.
- **CA13:** Dada uma nota de item descartado, quando o cliente pede esse mesmo item, então o bot o consulta e mostra. (Conferido no roteiro manual `scripts/avaliacao/roteiro-memoria.md`.)

## Matriz de testes
Seams confirmadas em 2026-12-28. **S1:** `AgenteAtendimento.responder` com `ChatModel` falso, relógio e agendador injetados. **S2:** a mesma porta com Postgres (`MemoriaAgenteIT`). **S3:** `GET /api/simulador/memoria`. **S4:** `scripts/avaliacao/roteiro-memoria.md` com o modelo real (manual, feito uma vez pelo humano, fora do CI; não bloqueia o merge).

| ID | CA/RN | Caminho exercitado | Técnica (partição/limite/decisão/erro/estado) | Entrada → resultado esperado | Nível (unit/integração/e2e) |
|---|---|---|---|---|---|
| T01 | CA02, RN02 | S1: um turno abaixo do gatilho | limite | 9 turnos → prompt do 10º tem os 9 literais; extrator não é chamado | unit |
| T02 | CA02, RN01, RN02 | S1: no gatilho | limite | 10 turnos, com tools → prompt do 11º tem notas + turnos 8 a 10 inteiros + mensagem nova | unit |
| T03 | RN02 | S1: resposta não espera a compactação | decisão | agendador parado → o 10º turno já devolveu a resposta e o extrator ainda não foi chamado | unit |
| T04 | RN04 | S1: segunda compactação | estado | já há notas, novo gatilho → o extrator recebe as notas anteriores; o prompt seguinte tem só as notas novas | unit |
| T05 | RN04 | S1: entrada do extrator | partição | turnos que saem têm resultado de `consultar_produto` → o pedido ao extrator tem as falas e não tem o resultado da tool | unit |
| T06 | CA03, RN06 | S1: endereço não literal | decisão | extrator devolve "01310-010", cliente escreveu "0131010" → trecho descartado, demais campos mantidos | unit |
| T07 | RN06 | S1: endereço literal, com espaços diferentes | decisão | "Rua  X, 10" ou "Rua X,10" escrito, "Rua X, 10" extraído → aceito | unit |
| T08 | RN06 | S1: endereço herdado | partição | trecho veio das notas anteriores e não está nos turnos que saem → aceito | unit |
| T09 | RN05 | S1: limites de tamanho | limite | texto com 200, 201 e em branco; lista com 11 → inteiro, cortado em 200, ausente; 10 itens | unit |
| T10 | CA04, RN07 | S1: falha abaixo do teto | erro | extrator lança exceção no 10º turno → 11º recebe os 10 literais e, ao terminar, há nova tentativa | unit |
| T11 | RN07 | S1: resposta fora do formato | erro | extrator devolve texto que não é o JSON esperado → igual à falha: memória intacta | unit |
| T12 | CA04, RN07 | S1: falha no teto | limite | extração falha do 10º ao 15º turno, com notas anteriores → 16º recebe as notas anteriores + 3 turnos | unit |
| T13 | CA05, RN09 | S1: pedido finalizado | estado | `finalizar_pedido` com status OK → próximo prompt só tem a mensagem nova | unit |
| T14 | RN09 | S1: `finalizar_pedido` recusado | decisão | tool devolve erro de negócio → a memória continua | unit |
| T15 | RN09 | S1: pedido finalizado e turno em fallback | decisão | tool OK e a chamada seguinte ao modelo falha → fallback, e a memória é apagada | unit |
| T16 | RN09 | S1: falha ao apagar | erro | exclusão lança exceção → o cliente recebe a resposta normal, sem fallback | unit |
| T17 | CA06, RN10 | S1: prazo de inatividade | limite | 24h exatas → histórico mantido; 24h + 1s → só a mensagem nova | unit |
| T18 | CA08, RN12 | S1: falha da API sem tool | erro | 2º turno falha → 3º recebe a mensagem do 2º | unit |
| T19 | CA08, RN12 | S1: falha da API depois de uma tool | erro | tool executada, chamada seguinte falha → próximo prompt sem chamada de tool sem resultado | unit |
| T20 | CA08, RN12 | S1: limite de iterações | erro | 5 chamadas com tool → próximo prompt tem a mensagem e nenhuma chamada sem resultado | unit |
| T21 | CA08, RN12 | S1: limite de tools | erro | 11 tools pedidas → idem | unit |
| T22 | RN12 | S1: resposta em branco | erro | texto em branco → fallback; próximo prompt tem as duas mensagens do cliente e nenhuma resposta vazia | unit |
| T23 | RN12 | S1: resposta cortada | erro | `max_tokens` → fallback; próximo prompt mantém a mensagem do cliente | unit |
| T24 | RN14 | S1: reset durante o turno | estado | teste existente `resetDuranteTurnoNaoRessuscitaConversa`, sem alteração | unit |
| T25 | D03 | S1: compactação termina depois da memória apagada | concorrência | compactação agendada, pedido finalizado, cliente volta, compactação roda → a memória nova não recebe as notas antigas | unit |
| T26 | CA10, RN16 | S1: opções de cache | decisão | turno com tool → `CONVERSATION_HISTORY` e `cacheToolResults` verdadeiros | unit |
| T27 | RN17 | Configuração inválida | limite | mantidos = compactar; compactar = teto; mantidos = 0 → a criação das propriedades falha; padrões → aceita | unit |
| T28 | RN08 | Prompt do sistema | regra | `PromptSistemaTest`: contém as regras de que a nota é dado e de que o pedido atual a vence | unit |
| T29 | CA01, RN01 | S2: reinício | estado | agente novo sobre o mesmo banco, depois de uma compactação e de um turno com tool → recebe notas e turnos | integração |
| T30 | CA09, RN13 | S2: duas empresas | partição | um cliente em cada empresa → prompts e `verMemoria` separados | integração |
| T31 | CA07, RN11 | S2: limpeza | partição | uma memória vencida e uma ativa → só a vencida some, com os eventos dela | integração |
| T32 | RN14 | S2: reset | estado | duas memórias → tabelas da sessão vazias | integração |
| T33 | RN11 | S1: falha em uma memória | erro | a exclusão da primeira lança exceção → a segunda é apagada | unit |
| T34 | CA11, RN15 | S3: memória compactada | partição | 200 com notas, `turnosLiterais` e `tokensExtracao` | unit |
| T35 | RN15 | S3: telefone sem cliente | partição | 200 com notas nulas e zeros; nenhum cliente criado | unit |
| T36 | RN15 | S3: telefone inválido | erro | ausente ou curto → 400 com `{"erro"}` | unit |
| T37 | CA12 | S1: conversa longa, com e sem compactação | regra | 14 turnos iguais, com o gatilho padrão e com um gatilho que nunca dispara → o texto enviado no 14º é menor com compactação e contém "uso M", que veio das notas | unit |
| T38 | CA13, RN08 | S4: roteiro de 14 mensagens | regra | conferências A1–A4 e B1–B4 do roteiro, entre elas: item descartado no início e pedido após a compactação → o bot consulta e mostra | e2e (manual, humano) |

RLS das tabelas novas: já conferido pelo `RlsIT` existente.

## Casos de borda e erros
- **Vazio:** primeira mensagem do cliente (sem memória) e extração que não encontra nada: as notas ficam vazias, e o corte acontece.
- **Limite:** 9 e 10 turnos (T01, T02), 15 turnos (T12), 24h exatas (T17), tamanhos (T09).
- **Concorrência:**
  - Dois turnos do mesmo cliente continuam em fila pelo lock atual, que só vale em uma instância. A #62 trata disso.
  - Mensagem que chega durante a compactação: o turno novo fica literal, e a compactação é gravada junto (comportamento da biblioteca).
  - Memória apagada durante a compactação: T25.
- **Banco fora do ar:** a leitura da memória faz parte do turno, então a falha cai no fallback, como as outras falhas técnicas.
- **Fallback depois de `finalizar_pedido` com sucesso:** o pedido fica, o chamado ganha `FALHA_TECNICA` como hoje, e a memória é apagada (T15).
- **Conversa com atendente:** o que é dito em `AGUARDANDO_HUMANO` ou `HUMANO` não entra na memória do agente, como hoje.
- **Texto malicioso do cliente:** pode acabar numa nota, mas chega ao modelo como dado (RN08), e preço e estoque continuam vindo só das tools.
- **Cliente que volta depois de 24h sem ter posto nada no carrinho:** precisa repetir o que procurava. Custo aceito (D08).

## Impacto
- **Banco/migrações:** V13 cria `ai_session`, `ai_session_index` e `ai_session_event`, copiadas do script da versão 2.1.0 da biblioteca, com RLS ligado. A criação automática da biblioteca fica desligada (`spring.ai.session.repository.jdbc.initialize-schema: never`). Uma versão futura que mude o schema exige migration nossa.
- **Dados existentes:** nada a migrar; a memória atual está em RAM e já some no deploy.
- **APIs públicas:** `AgenteAtendimento.verMemoria` e `GET /api/simulador/memoria`, novos. Nenhum contrato existente muda.
- **Prompt:** `sistema-atendimento.txt` ganha as regras da RN08.
- **Segurança e privacidade:** a memória passa a ficar no banco, com endereço e resultados de tools, por no máximo cerca de 25h depois da última atividade. As notas e o texto da conversa não vão para o log.
- **Performance:** cada iteração do turno passa a ler e gravar no banco. Nenhuma transação fica aberta durante a chamada ao modelo. A limpeza lê a última atividade de cada memória, uma por uma; aceitável enquanto só há memórias de um dia.
- **Custo:** a compactação acrescenta uma chamada ao modelo a cada 7 turnos, aproximadamente, e refaz o cache do histórico uma vez.
- **Testes existentes que mudam (autorizados pelo humano em 2026-12-28), todos no `AgenteSpringAiTest`:**

| Teste atual | Passa a provar |
|---|---|
| `limiteDeIteracoesNaoDeixaToolUseNaMemoria` | T20 |
| `limiteDeToolsNaoDeixaToolUseNaMemoria` | T21 |
| `turnoComFalhaNaoAlteraMemoria` | T18 |
| `falhaDepoisDeToolNaoDeixaToolUseNaMemoria` | T19 |
| `textoEmBrancoRetornaFallbackSemSujarMemoria` | T22 |
| `maxTokensRetornaFallbackSemSujarMemoria` | T23 |
| `janelaCheiaComecaEmMensagemDoCliente` | T02 |
| `deveInterromperTurno_quandoToolLancaExcecaoSemMarcador` (só o final; incluído em 2026-12-28) | RN12: o turno que falhou fica no histórico, sem chamada de tool sem resultado |
| `limiteDeToolsSomandoRodadasRetornaFallback` (só o final; incluído em 2026-12-28) | RN12: idem |

  A montagem do agente no `@BeforeEach` também muda, porque o construtor recebe a memória. As asserções dos demais testes ficam iguais.
- **Risco principal:** o encaixe dos advisors da Session API com o `LimiteIteracoesAdvisor` foi conferido só lendo o código. O ticket da troca começa pelos testes T19 a T21; se não encaixar, o worker para e escala.
- **Limite do gatilho:** o `TurnCountTrigger` da biblioteca dispara com **mais** turnos que o valor dado. Para compactar ao fim do 10º (RN02), ele recebe 9.
- **Ordem:** 1) `cacheToolResults`; 2) memória persistida, com as regras de fim; 3) compactação com notas. Entre 2 e 3, uma janela provisória com os últimos 5 turnos, sem notas, impede o histórico de crescer sem limite.
- **API real:** nenhum agente chama a API da Anthropic nem a da Voyage, em nenhum ticket. Só o humano faz o roteiro manual (T38), uma vez, depois do ticket 3 (estimativa de US$ 0,03).
- **Documentação:** o `CLAUDE.md` descreve a memória, a restauração do turno e o cache; atualizar junto com cada ticket.

## Perguntas em aberto
Nenhuma.
