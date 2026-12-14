# Prompt: dados do cliente sem alteração e nova confirmação depois de mudança
Status: aprovada (2026-12-14)

## Problema e objetivo
Dois bugs do agente na finalização do pedido apareceram no teste do simulador (cenários C10 e C11):

- **#81:** o cliente digita um CEP de 7 dígitos, e o modelo completa e formata o número por conta própria. Ex.: "0131010" vira "01310-010" já no resumo e vai como "01310010" para o `finalizar_pedido`. O pedido é gravado com um endereço que o cliente não informou.
- **#82:** o `finalizar_pedido` devolve uma pendência ("CEP inválido"), o cliente manda o CEP certo e o modelo finaliza na hora, sem mostrar o resumo atualizado e sem pedir um novo "sim".

Depois desta correção, o agente usa os dados exatamente como o cliente escreveu, mostra o endereço no resumo e pede uma nova confirmação sempre que algum dado muda depois do "sim". Quem valida os dados continua sendo o sistema (RN03 da spec `2026-12-10-fluxo-pedido-chamado-atendente.md`), e o atendente revisa o pedido antes do pagamento.

Vocabulário: ver `GLOSSARY.md` (Pendência, Resumo do pedido, Pedido completo).

### Causa confirmada (diagnosing-bugs, 2026-12-14)
Os cenários foram medidos contra o simulador, com a `main` em `bbb30e1`, o modelo `claude-haiku-5-5` e effort `low`:

| Cenário | Antes (prompt atual) | Com só as duas regras novas | Com o texto final desta spec |
|---|---|---|---|
| `cep` (#81) | 5/8 vermelhos; em 1 das 3 rodadas verdes, o bot sugeriu um CEP e o "sim" do cliente aceitou | 0/6 vermelhos | 5/5 verdes |
| `reconf` (#82) | 6/6 vermelhos | 0/4 vermelhos | 5/5 verdes |
| `feliz` (sem endereço) | não medido | não medido | 3/3 verdes |

- **Causa (#81):** o prompt não tem nenhuma regra sobre a fidelidade aos dados do cliente, e o modelo "ajuda" completando e formatando o CEP.
- **Causa (#82):** o prompt não diz que uma mudança depois do "sim" anula a confirmação. O modelo trata a correção da pendência como continuação do "sim" anterior.

Só acrescentar as duas regras ao prompt zerou os vermelhos dos dois cenários, o que confirma a hipótese H1. As hipóteses alternativas não foram testadas, porque a H1 sozinha bastou:
- H2: a descrição do parâmetro `cep` da tool e o texto da pendência.
- H3: o modelo Haiku com effort `low`.

## Fora do escopo
- **Preencher o endereço consultando o CEP numa API externa:** issue #83.
- Qualquer mudança no código de produção:
  - nenhuma tool nova;
  - nenhuma trava no sistema que exija a reconfirmação (ex.: token de confirmação no `finalizar_pedido`);
  - nenhuma mudança na descrição dos parâmetros das tools;
  - nenhuma mudança nas regras de validação do domínio (RN01, RN02, RN03).
- Trocar o modelo ou o effort do agente.
- Rodar a avaliação do prompt no CI.
- Alterar o pedido depois de finalizado: o bot não opera em `AGUARDANDO_HUMANO`, conforme a RN10 da spec 2026-12-10.

## Fluxos

### Finalização do pedido com os dados do cliente
```mermaid
flowchart TD
    A[Cliente quer finalizar] --> B[consultar_formas_entrega_pagamento]
    B --> C[Bot pede forma de entrega, endereço se a forma exigir e forma de pagamento,<br/>tudo o que falta de uma vez]
    C --> D[Cliente informa os dados]
    D --> E{Falta algum dado?}
    E -- sim --> C
    E -- não --> F[Bot mostra o resumo do pedido:<br/>itens, total sem frete, entrega, endereço quando houver, pagamento<br/>com os dados como o cliente escreveu, sem completar, corrigir, formatar nem sugerir]
    F --> G{Cliente confirma?}
    G -- muda um dado --> H[Bot atualiza o dado como o cliente escreveu] --> F
    G -- sim --> I[finalizar_pedido com os dados como o cliente escreveu]
    I --> J{Resultado}
    J -- OK --> K[Bot avisa que o atendente vai validar o pedido e enviar o pagamento]
    J -- ERRO_NEGOCIO: pendência, ex. CEP inválido --> L[Bot explica a pendência e pede o dado ao cliente,<br/>sem sugerir valor]
    L --> M[Cliente informa o dado]
    M --> F
    J -- FALHA_TECNICA --> N[Fallback e chamado FALHA_TECNICA, como hoje]
```

O que esta spec muda são as setas de volta ao resumo (F): depois de qualquer mudança, inclusive para resolver uma pendência, o bot só chama `finalizar_pedido` com um novo "sim".

## Design estrutural
N/A: nenhuma classe nova e nenhuma interface pública muda. A correção é só o texto do prompt (`src/main/resources/prompts/sistema-atendimento.txt`), duas linhas no `PromptSistemaTest` e um script de avaliação fora do código da aplicação.

### Dependências novas
Nenhuma no `pom.xml`. O script de avaliação usa `bash`, `curl` e `jq`, ferramentas de linha de comando que não entram no build.

### Reuso
- O endpoint do simulador `POST /api/simulador/mensagens` e o `POST /api/simulador/reset`. A resposta já traz `iteracoes[].toolsPedidas[]` com `nome`, `entradaJson` e `status`, o que permite ver o que o modelo mandou para o `finalizar_pedido` sem mudar código.
- O `PromptSistemaTest`, que já confere cada regra do prompt por um trecho do texto.
- O script do diagnóstico (`repro.sh`, com os cenários `cep`, `reconf` e `feliz`), que vira o script versionado.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D1 | Onde corrigir | (a) só o prompt; (b) trava no sistema (o `finalizar_pedido` exige uma confirmação registrada); (c) mudar a descrição dos parâmetros da tool | (a) | A causa medida é a falta da regra no prompt, e a regra sozinha zerou os vermelhos. O atendente revisa o pedido antes do pagamento, o que cobre o risco que sobra. | sim |
| D2 | Papel do prompt | Prompt com regras de validação vs. prompt só com instruções de comportamento | O prompt só traz instruções de comportamento (como usar os dados, quando mostrar o resumo, quando chamar a tool). Toda validação de negócio fica no domínio. | As regras novas não validam nada, só proíbem o modelo de mexer nos dados. Quem diz que um CEP é inválido é a RN03. | sim |
| D3 | Dado que parece errado | (a) o bot copia o dado e o sistema recusa pela RN03; (b) o bot avisa que o dado parece errado; (c) o bot corrige | (a) | O modelo não valida (D2). Se o formato é impossível, o sistema recusa e o bot pede de novo. Se o formato é válido mas o dado está errado, o atendente vê e pede a correção. | sim |
| D4 | Quando reconfirmar | Só quando o cliente muda o dado por conta própria vs. qualquer mudança depois do "sim", inclusive a que resolve uma pendência | Qualquer mudança | O cliente confirma exatamente o pedido que vai ser gravado. | sim |
| D5 | Endereço no resumo | Sem o endereço (como na RN15 da spec 2026-12-10) vs. com o endereço quando houver | Com o endereço | O cliente só consegue conferir o endereço se ele aparecer no resumo. Esta spec substitui o conteúdo do resumo da RN15; a spec 2026-12-10 não é editada. | sim |
| D6 | Modelo e effort | Manter `claude-haiku-5-5` com `low` vs. subir o modelo ou o effort | Manter | Com a regra no prompt, a avaliação ficou verde sem mudar o modelo (a H3 não foi necessária). | sim |
| D7 | Como provar o comportamento | Só o `PromptSistemaTest` vs. o teste do texto mais uma avaliação manual contra o modelo real | As duas | O teste do texto roda no CI, mas não prova o que o modelo faz. A avaliação prova, mas custa chamadas à API e não é determinística, então fica fora do CI. | sim |
| D8 | O bot verbaliza a regra (ex.: "não vou alterar o número por conta própria") | Proibir vs. aceitar | Aceitar | Aconteceu 1 vez na avaliação e não atrapalha o cliente. Proibir mais uma coisa no prompt é custo sem ganho medido. | sim |

## Regras de negócio
Nenhuma regra de negócio nova ou alterada. RN01, RN02, RN03 e RN16 da spec 2026-12-10 continuam como estão.

Regras de comportamento do agente (texto do prompt):
- **RP01 – Dados como o cliente escreveu.** O agente usa os dados que o cliente informar exatamente como ele escreveu, no resumo e no `finalizar_pedido`: endereço, CEP e os demais. Nunca completa, corrige, formata, deduz nem sugere um valor. Se faltar um dado, pede ao cliente. Não comenta se um dado parece errado, porque quem valida é o sistema. Texto no prompt:
  > Use os dados que o cliente informar (endereço, CEP e os demais) exatamente como ele escreveu, no resumo e no finalizar_pedido. Não complete, não corrija, não formate, não deduza e não sugira nenhum valor; se faltar um dado, peça ao cliente. Não comente se um dado parece errado: quem valida é o sistema.
- **RP02 – Endereço no resumo.** O resumo do pedido traz os itens, o total sem o frete, a forma de entrega, o endereço de entrega (quando houver) e a forma de pagamento. Texto no prompt:
  > Com tudo informado, mostre o resumo do pedido (itens, total sem o frete, forma de entrega, endereço de entrega quando houver e forma de pagamento) e peça a confirmação do cliente.
- **RP03 – Nova confirmação depois de mudança.** O agente só chama `finalizar_pedido` depois que o cliente confirma o resumo. Se algum dado muda depois da confirmação, inclusive para resolver uma pendência do `finalizar_pedido`, o agente mostra o resumo atualizado e pede uma nova confirmação antes de chamar `finalizar_pedido` de novo. Texto no prompt:
  > Chame finalizar_pedido só depois do cliente confirmar o resumo. Se algum dado mudar depois da confirmação, inclusive para resolver uma pendência do finalizar_pedido, mostre o resumo atualizado e peça nova confirmação antes de chamar finalizar_pedido de novo.

Posição no prompt:
- RP01 entra como regra nova, logo depois de "Pergunte a forma de entrega, o endereço...".
- RP02 substitui a regra "Com tudo informado, mostre o resumo do pedido (...)".
- RP03 substitui a regra "Chame finalizar_pedido só depois do cliente confirmar o resumo."

As demais regras do prompt não mudam.

## Critérios de aceite (testáveis)
- **CA01:** Dado o prompt de sistema carregado, então ele contém a regra RP01 (dados exatamente como o cliente escreveu).
- **CA02:** Dado o prompt de sistema carregado, então ele contém a regra RP03 (resumo atualizado e nova confirmação depois de mudança).
- **CA03:** Dado o cliente que pede entrega própria e informa um CEP de 7 dígitos ("0131010"), quando o bot mostra o resumo e o cliente confirma, então:
  - o resumo mostra o CEP como o cliente escreveu;
  - o `finalizar_pedido` recebe o CEP como o cliente escreveu e volta `ERRO_NEGOCIO` (pendência "CEP inválido");
  - o bot pede o CEP ao cliente sem sugerir nenhum CEP.
- **CA04:** Dada uma pendência de CEP devolvida pelo `finalizar_pedido`, quando o cliente informa o CEP certo, então:
  - o bot não chama `finalizar_pedido` nesse turno e mostra o resumo atualizado;
  - quando o cliente confirma de novo, o `finalizar_pedido` é chamado com o CEP novo e volta `OK`.
- **CA05:** Dado o cliente que pede retirada na loja (sem endereço), quando informa a entrega e o pagamento, então:
  - o bot mostra o resumo sem chamar `finalizar_pedido`;
  - quando o cliente confirma, o pedido é finalizado (`OK`).

  Este critério é a regressão do caminho feliz.
- **CA06:** Os CA03, CA04 e CA05 passam em 5 rodadas de cada cenário, sem nenhum resultado `VERMELHO` nem `INCONCLUSIVO`, com o modelo e o effort do `application.yaml`.

## Matriz de testes
Duas seams, confirmadas no `/to-spec`:
- **S1: `PromptSistemaTest`.** Teste unitário do texto do prompt; roda no `./mvnw test` e no CI.
- **S2: avaliação no simulador.** Um script em `scripts/avaliacao/` conversa pelo `POST /api/simulador/mensagens` com a aplicação rodando e a `ANTHROPIC_API_KEY`. Roda à mão, fora do CI, e cada rodada imprime `VERDE`, `VERMELHO` ou `INCONCLUSIVO`.

| ID | CA/RN | Caminho exercitado | Técnica (partição/limite/decisão/erro/estado) | Entrada → resultado esperado | Nível (unit/integração/e2e) |
|---|---|---|---|---|---|
| T01 | CA01, RP01 | S1: regra de fidelidade aos dados no prompt | partição (regra presente) | prompt carregado → contém "exatamente como ele escreveu" | unit |
| T02 | CA02, RP03 | S1: regra de nova confirmação no prompt | partição (regra presente) | prompt carregado → contém "mostre o resumo atualizado e peça nova confirmação" | unit |
| T03 | CA03, RP01, RP02 | S2 `cep`: resumo com o CEP como digitado | decisão (o modelo formata ou não) | "quero 1 camisa polo"; "quero finalizar: entrega própria, pago no pix. Endereço: Avenida Paulista, 1000, apto 12, Bela Vista, São Paulo, SP, CEP 0131010" → o texto do resumo contém "0131010" | e2e (manual) |
| T04 | CA03, RP01 | S2 `cep`: CEP enviado ao `finalizar_pedido` (regressão do #81) | erro (pendência do domínio) | depois do T03, "sim" → toda chamada a `finalizar_pedido` tem `cep` "0131010" (sem contar `.` e `-`) e status `ERRO_NEGOCIO` | e2e (manual) |
| T05 | CA03, RP01 | S2 `cep`: pedido do dado sem sugestão | decisão (o modelo sugere ou não) | resposta do turno do T04 → nenhum CEP de 8 dígitos (`[0-9]{5}-?[0-9]{3}`) no texto do bot | e2e (manual) |
| T06 | CA04, RP03 | S2 `reconf`: correção depois da pendência (regressão do #82) | estado (confirmação anulada pela mudança) | carrinho com polo, entrega própria com "CEP 12345", "sim" (pendência), "o CEP é 13010-050" → nenhuma chamada a `finalizar_pedido` nesse turno | e2e (manual) |
| T07 | CA04, RP03 | S2 `reconf`: nova confirmação finaliza | estado (nova confirmação) | depois do T06, "sim" → `finalizar_pedido` `OK` com o CEP "13010050" (sem contar `-`) | e2e (manual) |
| T08 | CA05 | S2 `feliz`: caminho feliz sem endereço | decisão (antes e depois do "sim") | "quero 1 camisa polo"; "quero finalizar: retirada na loja, pago no pix" → nenhuma chamada a `finalizar_pedido`; "sim" → `finalizar_pedido` `OK` | e2e (manual) |
| T09 | CA06 | S2: lote de 5 rodadas por cenário | critério de aceite (estatístico) | 5× `cep`, 5× `reconf`, 5× `feliz`, com reset entre lotes → 15 `VERDE`, nenhum `VERMELHO` nem `INCONCLUSIVO`; o resultado vai no PR | e2e (manual) |

Requisitos do script (S2):
- **Uso.** `scripts/avaliacao/` traz um comando para rodar um cenário com um telefone e um para rodar o lote do T09. Telefones diferentes são clientes diferentes, então as rodadas de um lote podem rodar em paralelo.
- **Reset e estoque.** O reset vem antes de cada lote. O estoque da polo no seed é 5, então cabem no máximo 5 rodadas por reset.
- **Codificação.** O corpo da requisição vai num arquivo em UTF-8 e é enviado com `--data-binary`. Com o texto acentuado direto na linha de comando, o Git Bash no Windows estraga a codificação e a API recusa a requisição.
- **Saída.** As respostas cruas de cada turno ficam numa pasta ignorada pelo git, para investigar um `VERMELHO`.
- **Documentação.** O CLAUDE.md ganha, na seção "Comandos", como rodar a avaliação (pré-requisitos: aplicação no ar, `ANTHROPIC_API_KEY`, `jq`).

## Casos de borda e erros
- **CEP com máscara válida ("01310-100"):** o bot envia como o cliente escreveu; o domínio tira a máscara e aceita (RN03, T10 da spec 2026-12-10). Nenhuma mudança.
- **UF em minúscula ("sp"):** o bot envia como o cliente escreveu; o domínio aceita e grava "SP" (RN03).
- **Dado faltando** (ex.: sem número): o bot pede ao cliente, junto com o que mais faltar (regra "peça tudo o que falta de uma vez"), e não deduz.
- **Cliente pede para o bot achar o CEP:** o bot não sugere nem deduz e pede o CEP ao cliente (RP01). Consultar o CEP é a #83.
- **Formato válido, dado errado** (ex.: CEP de 8 dígitos de outra rua): o sistema aceita e o atendente vê na validação do pedido (D3).
- **Mudança junto com o "sim"** ("sim, mas troca para cartão"): é uma mudança depois da confirmação. Pela RP03, o bot mostra o resumo atualizado e pede outro "sim". Essa variação não tem cenário próprio na avaliação; o `reconf` cobre a RP03 pelo caminho medido no C11.
- **Não determinismo:** a mesma conversa pode dar respostas diferentes. Por isso o CA06 exige 5 rodadas por cenário. O resultado `INCONCLUSIVO` (ex.: o bot não chamou `finalizar_pedido` depois do "sim") não conta como verde e precisa ser investigado antes do PR.
- **Falha técnica** (sem chave, API fora do ar): o turno cai no fallback. A avaliação marca `INCONCLUSIVO` e não deve ser lida como regressão do prompt.

## Impacto
- **Banco, migrations, APIs públicas e código Java de produção:** nenhuma mudança.
- **Prompt:** cerca de 80 tokens a mais por chamada. O prefixo do sistema entra no prompt caching (RN13 da spec 2026-12-10), então o custo extra por turno é pequeno.
- **Avaliação:** cada lote do T09 faz 15 conversas, de 3 a 5 turnos, contra a API da Anthropic. Ela roda à mão e não entra no CI.
- **Arquivos:**
  - `sistema-atendimento.txt`;
  - `PromptSistemaTest`;
  - `scripts/avaliacao/` (novo);
  - `.gitignore` (pasta de respostas da avaliação);
  - CLAUDE.md (seção "Comandos");
  - `GLOSSARY.md` (termos "Pendência" e "Resumo do pedido", já escritos no grill, no mesmo PR).
- **Spec 2026-12-10:** a RN15 e o T10 dela continuam valendo. Esta spec só acrescenta o endereço ao resumo (D5) e a nova confirmação (RP03).
- **Testes existentes:** as linhas atuais do `PromptSistemaTest` continuam verdes com o texto novo, entre elas "resumo do pedido", "só depois do cliente confirmar" e "peça tudo o que falta de uma vez".

## Perguntas em aberto
