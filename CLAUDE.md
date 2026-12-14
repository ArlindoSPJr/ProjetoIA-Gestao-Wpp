# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Estado do projeto

Projeto em fase inicial: uma demo do agente de atendimento está sendo construída (ver o plano abaixo). O produto planejado, as decisões já tomadas e as decisões em aberto estão em `docs/contexto.md`. **Leia esse arquivo antes de propor arquitetura ou funcionalidades.** Não trate itens listados como "Propostas" ou "Decisões em aberto" como decididos; pergunte ao usuário.

É um projeto de estudos (o objetivo principal é aprender) e também portfólio para vaga júnior de backend Java. Prefira explicar o porquê das escolhas a só entregar código.

## Fluxo de trabalho

- **Toda** implementação (feature, bug, refactor, mudança de comportamento) passa pela skill **dev-flow**: grill (`/grill-with-docs`), spec aprovada (`/to-spec`), tickets (`/to-tickets`, sub-issues de ~500 linhas de lógica), um worker do Orca por ticket com TDD e review cega, PR direto na `main`.
- A única exceção é mudança trivial (texto, log, renomear, ajuste de doc): branch + PR direto, com os comandos da seção "Comandos" passando.
- Nenhum agente faz merge: todo PR passa pelo merge do humano.
- Pré-requisitos no GitHub, configurados pelo humano: branch protection na `main` (exigir PR e CI verde) e "Automatically delete head branches".

## Testes

Siga `.claude/rules/testing.md`. Cobertura sobe cobrindo **caminhos diferentes** (partições, limites, branches, erros), nunca repetindo casos da mesma lógica.

## Limites de qualidade (fonte de verdade: Quality Gate do Sonar)

| Métrica | Limite | Onde é configurado |
|---|---|---|
| Issues novos | 0 | Sonar |
| Cobertura no código novo (linha e branch) | ≥ 80% | JaCoCo (`jacoco:check` no pom.xml) + Sonar |
| Duplicação no código novo | ≤ 3% | Sonar |
| Complexidade cognitiva por método | ≤ 15 | Sonar (java:S3776) |
| Complexidade ciclomática por método | ≤ 10 | Sonar (java:S1541) |
| Mutation score | ≥ 60% | PIT (`mutationThreshold` no pom.xml) |

## Dependências (validação obrigatória)

Antes de declarar qualquer dependência no `pom.xml`, confirme que ela existe e é a certa. Nomes inventados por IA podem ter sido registrados por atacantes ("slopsquatting").

1. **Existe no Maven Central** com `groupId:artifactId:version` exatos (falha se não existir):

   ```bash
   ./mvnw -B dependency:get -Dartifact=<groupId>:<artifactId>:<version> -Dtransitive=false
   ```

2. **É a dependência certa**: groupId de um publisher conhecido (ex.: `org.springframework`), repositório de código vinculado, uso relevante, release nos últimos 12 meses. Desconfie de groupId/artifactId quase iguais aos de projetos famosos.
3. **Versão fixa**: explícita, ou gerenciada pelo BOM do Spring Boot. Nada de `LATEST`, `RELEASE` ou faixas `[1.0,)`.
4. **Sem vulnerabilidades conhecidas** na versão escolhida (GitHub Advisory Database; a lista precisa voltar vazia):

   ```bash
   gh api -X GET advisories -f ecosystem=maven -f affects=<groupId>:<artifactId>@<version> --jq '.[] | .ghsa_id + " " + .severity'
   ```

   Depois do merge, o Dependabot (`.github/dependabot.yml`) vigia as dependências e abre PRs de atualização e de segurança.

5. Prefira os starters do Spring Boot (`spring-boot-starter-*`) a bibliotecas avulsas para a mesma função.
6. Registre cada dependência nova na seção "Dependências novas" da spec. Se qualquer item acima falhar, não adicione: pare e pergunte ao humano.

## Proibições

- Não baixar limites de cobertura, mutação ou Quality Gate, nem editar a configuração do Sonar, do JaCoCo ou do PIT (incluindo `excludes`).
- Não usar `// NOSONAR`, `@SuppressWarnings`, `@Disabled`, `@Ignore`, `assumeTrue(false)` ou `-DskipTests` para passar em checagem.
- Não apagar nem enfraquecer testes existentes. Se um teste parece errado, pare e pergunte.
- Não adicionar dependências fora da spec ou do plano.
- Não fazer merge, force push na branch principal ou alteração de segredos (`application-*.yml` com credenciais, variáveis de ambiente).
- Não alterar uma spec aprovada (`docs/specs/`). Divergência = perguntar ao humano.

## Comandos

Use o Maven Wrapper (`./mvnw` no Bash, `.\mvnw.cmd` no PowerShell):

```bash
./mvnw spring-boot:run                       # sobe a aplicação
./mvnw test                                  # testes unitários (*Test), sem banco e sem Docker
./mvnw test -Dtest=NomeDaClasseTest          # uma classe de teste
./mvnw test -Dtest=NomeDaClasseTest#metodo   # um método de teste
./mvnw clean package                         # gera o jar em target/
./mvnw clean verify                          # unitários + integração (*IT, Testcontainers, precisa do Docker) + cobertura (JaCoCo, falha abaixo de 80% de linha ou branch)
./mvnw test-compile org.pitest:pitest-maven:mutationCoverage   # mutação (PIT, falha abaixo de 60%)
```

O banco está ligado: PostgreSQL no Supabase, com URL, usuário e senha lidos do `.env` (`SUPABASE_DB_URL`, `SUPABASE_DB_USER`, `SUPABASE_DB_PASSWORD`; ver `.env.example`). O Flyway aplica o schema de `src/main/resources/db/migration` e o seed da Loja Demo de `src/main/resources/db/demo` (as duas locations estão em `spring.flyway.locations`; tirar o seed de produção = remover a location `db/demo`). O Hibernate só valida o schema (`ddl-auto: validate`).

Testes: `./mvnw test` roda só os `*Test` (unitários, repositórios mockados, sem PostgreSQL e sem Docker). Os que precisam de banco terminam em `IT` e rodam no `./mvnw verify` (Failsafe), com `pgvector/pgvector:pg17` via Testcontainers (`TestcontainersConfiguration`), então o Docker precisa estar rodando. Nenhum teste usa chave da Anthropic (o `ChatModel` do Spring AI é mockado; nenhum teste chama a API real). O mesmo vale para a Voyage: os testes usam um `EmbeddingModel` falso e nunca chamam a API dela.

Demo do simulador (precisa de `ANTHROPIC_API_KEY`): copie `.env.example` para `.env` (ignorado pelo git) e preencha a chave, ou exporte a variável de ambiente. O Spring importa o `.env` via `spring.config.import` e `spring.ai.anthropic.api-key` lê `ANTHROPIC_API_KEY`.

```powershell
.\mvnw.cmd spring-boot:run   # depois abrir http://localhost:8080
```

Se o bot só responder "vou chamar um atendente", confira a ANTHROPIC_API_KEY e os logs (o `log.warn` do `AgenteSpringAi` mostra o erro). O primeiro turno que falha devolve o fallback, abre um chamado `FALHA_TECNICA` e tira a conversa do `BOT`; as mensagens seguintes recebem a `MENSAGEM_AGUARDANDO_ATENDENTE` fixa, sem chegar ao agente, até o `/reset` (use-o para testar de novo).

Avaliação do prompt contra o simulador (`scripts/avaliacao/`, bash + curl + jq): serve para conferir uma mudança em `sistema-atendimento.txt` com o modelo de verdade. Pré-requisitos: aplicação no ar em `localhost:8080` (ou `BASE=<url>/api/simulador`), `ANTHROPIC_API_KEY` configurada e `jq` instalado. `scripts/avaliacao/cenario.sh cep|reconf|feliz TELEFONE` roda um cenário com um cliente e imprime uma linha `VERDE`, `VERMELHO` ou `INCONCLUSIVO` (falha técnica, resposta inválida ou o bot não chamou `finalizar_pedido` onde devia: investigue, não é verde). `scripts/avaliacao/lote.sh [N]` faz o reset e roda N rodadas (padrão e máximo 5, porque o estoque da polo no seed é 5) de cada cenário em paralelo, com telefones distintos, e termina com um resumo e código de saída diferente de 0 se algum resultado não for `VERDE`. As respostas cruas de cada turno ficam em `scripts/avaliacao/runs/` (ignorada pelo git), para investigar um `VERMELHO`. É manual: não entra no CI e cada rodada gasta chamadas reais à API da Anthropic.

Upload da base de conhecimento: `spring.servlet.multipart.max-file-size: 10MB` e `max-request-size: 11MB` (a folga de 1 MB cobre o overhead do multipart; com 10MB nos dois, o arquivo de exatamente 10 MB seria barrado antes do serviço, que aceita 10.485.760 bytes). `resolve-lazily: true` faz o upload ser lido dentro da chamada do handler, para o `@ExceptionHandler` do controller pegar o estouro de tamanho (413). O `SimuladorUploadIT` sobe o Tomcat real, sem banco e sem Docker, e roda no `verify`.

Base de conhecimento: `VOYAGE_API_KEY` também vai no `.env` (ver `.env.example`) e só é usada pelo `VoyageEmbeddingModel` (embeddings) e pelo `VoyageReranker` (rerank da busca), ambos do `conhecimento`; sem ela o cadastro e a busca de documentos falham com `FalhaEmbeddingException`, e o agente também não consegue responder dúvidas sobre a loja (a tool `consultar_base_conhecimento` embute a pergunta e reranqueia os candidatos pela Voyage; falha de qualquer uma é falha técnica e o turno cai no fallback, com `FalhaRerankException` no caso do rerank). Produto e carrinho seguem sem ela.

Cada iteração do loop (chamada à API: finish reason, tokens, tokens de cache lidos e gravados, tools pedidas) é registrada no `RegistroTurno` pelo `LimiteIteracoesAdvisor` e volta em `AgenteResponse.iteracoes`; a página mostra isso na seção "Iterações do último turno", com um selo de status (`OK`, `ERRO_NEGOCIO`, `FALHA_TECNICA`, `NAO_EXECUTADA`) e o erro de cada tool. A resposta do simulador é `{texto, iteracoes, fallback}`. O agente liga o prompt caching da Anthropic com a estratégia `CONVERSATION_HISTORY` (o `AgenteSpringAi` configura), e a página mostra por iteração e no resumo do turno quantos tokens vieram do cache e quantos foram gravados. Os tokens de entrada do `Usage` do Spring AI já somam os de cache lidos e gravados, então a página mostra o cache como parte da entrada, não somada a ela. Para ver o JSON de requisição e resposta de cada rodada no terminal, troque o `SimpleLoggerAdvisor` para DEBUG em `logging.level` no `application.yaml`.

Modelo, effort e limite de iterações do agente ficam no bloco `agente:` do `application.yaml`. O `OutputConfig` (effort) vem do SDK da Anthropic que o Spring AI traz transitivamente; não há dependência direta de `anthropic-java` no `pom.xml`.

O limite do loop tem duas camadas: `agente.max-iteracoes` (principal, 5 chamadas à API por turno, aplicado pelo `LimiteIteracoesAdvisor`) e `spring.ai.tools.limits.max-total-tool-calls` (rede de segurança, 10 tools por turno, do próprio Spring AI). Estourar qualquer uma devolve a mensagem de fallback e restaura a memória ao estado de antes do turno; o `AtendimentoService` então abre o chamado `FALHA_TECNICA`.

Diagramas do RAG (visão geral, ingestão, consulta e busca híbrida) em `docs/arquitetura/img/rag-*.png`, com o SVG ao lado; a descrição em texto fica em `docs/arquitetura/rag.md`.

Histórico do fluxo anterior: o plano da demo está em `docs/superpowers/plans/2026-11-20-demo-agente-atendimento.md` (spec em `docs/superpowers/specs/`). `docs/superpowers/`, `docs/plans/` e `docs/reviews/` são registros de antes do dev-flow.

## Estrutura da demo (pacotes sob `app.gestaoIAWpp`)

Cada classe fica no pacote do seu módulo (sem pacotes técnicos como `entity/` ou `service/`); testes no pacote espelho. Regras de fronteira entre módulos: seção "Arquitetura: monolito modular".

- `comum/`: `ErroDeNegocio`, interface marcadora das exceções de domínio cuja mensagem o cliente pode ler (pedido recusado por uma regra, sistema saudável); exceção sem o marcador é falha técnica. Não tem lógica nem depende de ninguém (ver `docs/adr/0001-erro-de-negocio-marcado-no-dominio.md`).
- `empresa/`: `NumeroWhatsapp` + `NumeroWhatsappRepository` (o número de atendimento, `phone_number_id`, aponta para a empresa), `NumeroWhatsappService` (`empresaDoNumero`: devolve o id da empresa do número ativo) e `NumeroNaoCadastradoException`.
- `cliente/`: `Cliente` (interna), `ClienteRepository` e `ClienteService` (identifica o cliente por empresa e `user_id`, criando-o com `INSERT ... ON CONFLICT DO NOTHING`). `identificar` e `buscar` devolvem `ClienteResumo` (`id`, `userId`, `telefone`), nunca a entidade.
- `produto/`: entidades do catálogo (`Produto`, `Opcao`, `ValorOpcao`, `Variante`: o que se vende é a variante, com preço e estoque próprios), `ProdutoRepository`, `VarianteRepository` (`daEmpresa`, e `baixarEstoque`/`devolverEstoque` como `UPDATE` nativo atômico), exceções e records de domínio. `ProdutoService` (busca por pontuação tolerante a acento e disponibilidade; a regra de negócio dos produtos mora aqui, não nas tools) é a única porta de estoque e de dados de variante para fora do módulo: `buscar`, `consultarDisponibilidade`, `listarVariantes`, `baixarEstoque`, `devolverEstoque`, `resumirVariantes`. Entidades e repositórios são internos.
- `carrinho/`: `Carrinho`, `ItemCarrinho` (guarda só o `varianteId`, sem `@ManyToOne` para `Variante`), `StatusCarrinho`, `CarrinhoRepository` (criação do carrinho `ABERTO` e upsert do item em SQL nativo com `ON CONFLICT`) e `CarrinhoService`: carrinho persistido no banco, no máximo um `ABERTO` por cliente (`idDoAberto(empresaId, clienteId)` devolve o id do carrinho `ABERTO` do cliente na empresa, ou vazio); adicionar baixa o estoque e grava o item na mesma transação, remover devolve, o resumo usa o preço atual da variante e o reset da demo devolve o estoque e apaga os carrinhos abertos da empresa. Estoque e dados de variante vêm da API do `ProdutoService`. As queries nativas de escrita limpam o contexto de persistência (`clearAutomatically`): leia de novo o que precisar depois delas.
- `pedido/`: o pedido e as formas de entrega e de pagamento por empresa. `PedidoService` é a API: `consultarFormas(empresaId)` (formas ativas da empresa, cada lista por nome, com `exigeEndereco` na entrega; RN06), `finalizar` (RN01–RN05: só grava o pedido completo, publica `PedidoFinalizado`, consumido de forma síncrona pelo módulo `conversa`) e `reiniciarDemo(empresaId)` (apaga os pedidos da empresa; os endereços saem pelo `ON DELETE CASCADE`). Entidades `Pedido`, `PedidoEndereco`, `FormaEntrega` e `FormaPagamento` e seus repositórios são internos: os repositórios estendem `Repository` (sem `findById`) e toda leitura filtra por `empresaId` (RN16); cliente, carrinho e formas são ids simples, e o isolamento por empresa é garantido pelas chaves estrangeiras compostas da V6. API: `StatusPedido`, `Endereco`, `NovoPedido`, `PedidoResumo`, `FormasDisponiveis` (com `FormaEntregaResumo` e `FormaPagamentoResumo`), `PedidoFinalizado` e as exceções `PedidoIncompletoException` e `PedidoJaAguardandoValidacaoException` (ambas `ErroDeNegocio`). Depende de `carrinho` e `comum`.
- `conhecimento/`: a base de conhecimento (RAG) da loja. `ConhecimentoService` é a API: `cadastrar` (valida RN06, divide o Markdown por seção com o `DivisorDeTrechos`, grava o `DocumentoLoja` e os trechos com embedding na mesma transação), `listar` e `apagar` (documento e trechos) por empresa, e `buscar` (busca híbrida filtrada por `empresaId`: `candidatos` junta, por RRF, os 20 mais próximos do `PgVectorStore` (sem corte de similaridade) e os 20 da `BuscaLexical` (full-text nativo do Postgres, OR dos termos, sem acento, radical do português); o `VoyageReranker` dá a nota de cada candidato e voltam até `top-k` trechos com nota ≥ `corte-relevancia`, da maior para a menor; `top-k`, `candidatos`, `rrf-k`, `corte-relevancia` e o bloco `rerank` ficam no `ConhecimentoProperties`, e `similaridade-minima` não existe mais). Os trechos ficam no `PgVectorStore` do Spring AI, na tabela `trecho_documento` (migration V4; a V5 acrescenta a coluna gerada `busca_texto` e o índice GIN da busca lexical). O embedding vem da Voyage AI pelo `VoyageEmbeddingModel` (nosso `EmbeddingModel` sobre `RestClient`: `voyage-4-lite`, 1024 dimensões, lotes, timeouts de conexão e leitura e até 2 retentativas em 429, 5xx e timeout, tudo configurável no bloco `conhecimento.embedding`). Exceções `DocumentoInvalidoException`, `DocumentoNaoEncontradoException` e `PerguntaInvalidaException` implementam `ErroDeNegocio`; `FalhaEmbeddingException` e `FalhaRerankException` são falhas técnicas. Entidade, repositório, `DivisorDeTrechos`, `VoyageEmbeddingModel`, `VoyageReranker`, `NotaRelevancia` e `BuscaLexical` são internos. O rerank usa a mesma URL base e a mesma chave do embedding (`conhecimento.embedding`), com o modelo `rerank-3-lite` e timeouts e retentativas próprios no bloco `conhecimento.rerank`. Decisão da busca híbrida: `docs/adr/0004-busca-hibrida-full-text-nativo-e-rerank-voyage.md`. `prepararArquivo` e `prepararTexto` (extração e estruturação do texto antes do cadastro), a tool `consultar_base_conhecimento` (em `ai/tools/`) e as regras no prompt já existem; os endpoints e a seção da página ficam no `simulador`. Decisão de usar o Spring AI no módulo: `docs/adr/0003-modulo-conhecimento-usa-spring-ai.md`.
- `conversa/`: a conversa de cada cliente com a loja, as mensagens e o chamado ao atendente. `ConversaService` é a API: `registrarMensagemDoCliente` (grava e devolve o `EstadoConversa`), `registrarRespostaDoBot`, `chamarAtendente` (único jeito de abrir um chamado, RN07: reaproveita o aberto da conversa), `aoFinalizarPedido` (listener **síncrono** de `PedidoFinalizado`, na mesma transação de quem publica: se falhar, o pedido também é desfeito; ADR `docs/adr/0005-eventos-que-nao-podem-se-perder-sao-sincronos.md`), `chamadosAbertos` e `reiniciarDemo(empresaId)` (roda antes do reset do pedido, porque o chamado referencia o pedido). API: `EstadoConversa`, `MotivoChamado`, `ChamadoResumo`, `EventoAtendimento` e `TipoEventoAtendimento`; `EventoAtendimento` é publicado e o `CanalAtendimento` (módulo `simulador`) o consome depois do commit. Entidades `Conversa`, `MensagemConversa` e `Chamado` e seus repositórios são internos: os repositórios estendem `Repository` (sem `findById`) e toda leitura filtra por `empresaId`; o isolamento por empresa é garantido pelas chaves estrangeiras compostas (ADR `docs/adr/0006-isolamento-por-empresa-no-dominio-e-no-banco.md`). Depende de `pedido` e `comum`.
- `ai/`: `AgenteAtendimento` (a porta da IA); `AgenteSpringAi` (monta o `ChatClient` com os advisors e roda o turno: memória por cliente, snapshot/restauração em caso de falha, fallback); `LimiteIteracoesAdvisor` (o `ToolCallingAdvisor` com teto de chamadas à API); `RegistroTurno` (iterações do turno e o desfecho de cada tool); `ToolCallbackMonitorado` (decorator package-private que o `AgenteSpringAi` monta em volta de `tools.callbacks()`: classifica o desfecho de cada tool, registra no `RegistroTurno` e devolve ao modelo a mensagem do erro de negócio, ou lança `FalhaTecnicaNaToolException` e interrompe o turno em falha técnica); `StatusTool` (`OK`, `ERRO_NEGOCIO`, `FALHA_TECNICA`, `NAO_EXECUTADA`); `ToolRegistry` (junta os `AgentTool` na ordem do `@Order`); `AgentTool` (interface marcadora das tools); `ContextoTool` (lê `empresaId` e `clienteId` do `ToolContext`); `AgenteResponse` (`texto`, `iteracoes`, `fallback`: verdadeiro quando o turno caiu no fallback), `IteracaoTurnoResponse` e `ToolPedidaResponse` (`nome`, `entradaJson`, `status`, `erro`) na raiz (API do módulo). `ai/tools/`: `ProdutoTool` (`consultar_produto`, `consultar_estoque`), `CarrinhoTool`, `ConhecimentoTool` (`consultar_base_conhecimento`), `PedidoTool` (`consultar_formas_entrega_pagamento`, `finalizar_pedido`) e `AtendenteTool` (`chamar_atendente`), adaptadores do `ProdutoService`, do `CarrinhoService`, do `ConhecimentoService`, do `PedidoService` e do `ConversaService`; `IdVariante` e `IdForma` (texto do modelo → UUID da variante e da forma de entrega/pagamento, lançam `ArgumentoInvalidoException`, que implementa `ErroDeNegocio`); `ai/tools/dto/`: as respostas das tools. Guia em "Como criar uma tool"; prompt em `src/main/resources/prompts/sistema-atendimento.txt`. A memória de conversa de um cliente fica no `ChatMemory` compartilhado durante o turno; qualquer código futuro que limpe a memória de um cliente (handoff, `ENCERRADA`, expiração) precisa segurar o lock desse cliente (como o `responder` faz). O reset do simulador hoje não segura, o que é aceito na demo.
- `atendimento/`: `AtendimentoService.processarMensagem(phoneNumberId, userId, telefone, texto)`, entrada agnóstica de canal (o futuro webhook do WhatsApp chama o mesmo serviço): resolve número → empresa (via `NumeroWhatsappService`) → cliente, grava a mensagem do cliente na conversa e, se a conversa está em `BOT`, chama o agente com `empresaId` e `clienteId`; fora do `BOT` responde a `MENSAGEM_AGUARDANDO_ATENDENTE` fixa, sem chamar o agente. Se `AgenteResponse.fallback` é verdadeiro, abre um chamado `FALHA_TECNICA`. Toda resposta é gravada como do `BOT`. Depende de `conversa`.
- `simulador/`: endpoints REST `/api/simulador/*` (`/mensagens`, `/estado` com o carrinho e as variantes, `/reset`, que roda nesta ordem: o agente, `ConversaService.reiniciarDemo`, `PedidoService.reiniciarDemo` e o reset do carrinho) e a página `src/main/resources/static/index.html`. Usa o número `simulador.phone-number-id` do seed e `user_id = "BR.SIM" + telefone só com dígitos`. Chama `NumeroWhatsappService` e recebe `ClienteResumo`.
  - Base de conhecimento (a empresa vem de `simulador.phone-number-id`): `POST /api/simulador/conhecimento/extracoes` (multipart, parte `arquivo`; ou JSON `{texto}`) devolve `{texto, aviso}`; `POST /conhecimento/documentos` (JSON `{titulo, texto, origem}`) devolve 201; `GET /conhecimento/documentos`; `DELETE /conhecimento/documentos/{id}` devolve 204. A página tem a seção "Base de conhecimento": enviar arquivo ou colar texto, revisar o texto preparado com o aviso, título, cadastrar, listar e apagar.
  - Atendimento (a empresa vem de `simulador.phone-number-id`, nunca do cliente HTTP; sem autenticação, só na demo): `GET /api/simulador/atendimento/eventos` (`text/event-stream`) inscreve o cliente no `CanalAtendimento` e `GET /api/simulador/atendimento/chamados` devolve os chamados abertos (`ChamadoResumo`: motivos, cliente e pedido). O `CanalAtendimento` guarda um `SseEmitter` (timeout de 30 min) por inscrito, agrupados por empresa, e escuta `EventoAtendimento` com `@TransactionalEventListener(AFTER_COMMIT)` (nada sai se a transação reverte): envia só aos inscritos da empresa do evento, na thread de quem publicou, e remove o inscrito cujo envio falha sem afetar a operação (RN11, melhor esforço). A inscrição envia um comentário SSE inicial (`conectado`) porque o Spring só envia os cabeçalhos no primeiro `send`. O `GET` dos chamados é a fonte da verdade; evento perdido (reconexão, timeout) se recupera por ele. Envio assíncrono, heartbeat e várias instâncias ficam para a #65. Teste manual sem painel: `curl -N http://localhost:8080/api/simulador/atendimento/eventos` num terminal enquanto se conversa pelo simulador.
  - Os handlers das exceções da base (RN20: 400, 404, 413, 415, 422, 503 com mensagem fixa; corpo `{"erro": ...}`) ficam no `SimuladorController`. O estouro do multipart (`MaxUploadSizeExceededException` -> 413) é pego ali porque `spring.servlet.multipart.resolve-lazily: true` faz o upload ser lido dentro da chamada do handler; sem isso a exceção vem antes de existir handler e um `@ExceptionHandler` local não a pegaria.

Regra das camadas: as tools (`ai/tools/`) só delegam ao domínio (`ProdutoService`, `CarrinhoService`, `ConhecimentoService`, `PedidoService`, `ConversaService`); nenhuma regra de negócio fica em `ProdutoTool`/`CarrinhoTool`/`ConhecimentoTool`/`PedidoTool`/`AtendenteTool`. `empresaId` e `clienteId` vêm do `ToolContext` via `ContextoTool` (preenchido pelo `AgenteSpringAi`), nunca do modelo: o modelo só informa `varianteId`, termo, quantidade, `pergunta` (a da base de conhecimento), os ids das formas de entrega e de pagamento e o endereço em campos soltos; a confirmação do cliente antes de finalizar é regra do prompt, não parâmetro.

## Arquitetura: monolito modular

Cada pacote de primeiro nível sob `app.gestaoIAWpp` é um módulo do Spring Modulith. Cada um declara em `package-info.java` o `@ApplicationModule(allowedDependencies = ...)` da tabela.

| Módulo | `allowedDependencies` | O que é |
|---|---|---|
| `comum` | nenhum | marcador `ErroDeNegocio` compartilhado pelos domínios e pelo `ai` |
| `empresa` | nenhum | número de atendimento → empresa |
| `cliente` | nenhum | identificação do cliente por empresa e `user_id` |
| `produto` | `comum` | catálogo, busca, disponibilidade e estoque |
| `carrinho` | `produto`, `comum` | carrinho persistido; reserva estoque pela API do produto |
| `pedido` | `carrinho`, `comum` | pedido completo e formas de entrega/pagamento por empresa |
| `conversa` | `pedido`, `comum` | conversa por cliente, mensagens e chamado ao atendente |
| `conhecimento` | `comum` | base de conhecimento (RAG): documentos da loja, trechos e busca por embedding |
| `ai` | `produto`, `carrinho`, `pedido`, `conversa`, `conhecimento`, `comum` | agente, advisor, registry e as tools de produto, carrinho, conhecimento, pedido e atendente (`ai/tools/`) |
| `atendimento` | `empresa`, `cliente`, `conversa`, `ai` | entrada agnóstica de canal |
| `simulador` | todos os outros | interface da demo (REST + página) |

Regra fixa: `empresa`, `cliente`, `produto`, `carrinho`, `pedido` e `conversa` (os módulos de gestão) nunca dependem de `ai`, `atendimento` ou `simulador`. Eles também não importam `org.springframework.ai`. Exceção declarada: `conhecimento` pertence ao lado da IA e importa `org.springframework.ai` (`VectorStore`, `EmbeddingModel`; ADR 0003), mas continua sem depender de `ai`, `atendimento` e `simulador`. O Modulith não cobre biblioteca externa, então essa parte vale na review.

- **API de um módulo** = tipos `public` na raiz do pacote: serviços, records, exceções (e, no `ai`, `AgenteAtendimento`, `AgentTool`, `ContextoTool`, os `*Response`). Entidades JPA e repositórios são *package-private*; subpacotes (`ai/tools`, `ai/tools/dto`) são internos, e outro módulo que os use falha no `verify()`.
- **Construtor de serviço que recebe repositório** (`ProdutoService`, `CarrinhoService`, `ClienteService`, `NumeroWhatsappService`, `PedidoService`, `ConversaService`) é *package-private*: o Spring injeta por reflexão. Teste de outro módulo que precisa desses serviços monta-os pelas fábricas dos fixtures (`CatalogoTeste`, `CarrinhoTeste`), nunca com `new`. O construtor sem argumentos das entidades continua `protected` (exigência do Hibernate).
- **`ModulosTest`** roda no `./mvnw test` (sem Spring e sem banco). Falha em ciclo, tipo interno usado de fora ou dependência fora do `allowedDependencies`, e regenera o diagrama `docs/arquitetura/components.puml`, que vai no mesmo PR.

### Como criar um módulo

(ex.: `atendente`)

1. Pacote de primeiro nível sob `app.gestaoIAWpp`.
2. `package-info.java` com `@ApplicationModule(allowedDependencies = {...})`, listando só o necessário.
3. API na raiz (serviço, records, exceções); entidades e repositórios *package-private*.
4. Uma linha nova na tabela de dependências acima.
5. `./mvnw test`: o `ModulosTest` valida e regenera o diagrama.

### Como criar uma tool

1. Classe `@Component` em `ai/tools/`, implementando `AgentTool`, com `@Order`; DTOs em `ai/tools/dto/`.
2. A tool só delega à API pública do domínio; nenhuma regra de negócio fica nela.
3. Se o domínio ainda não está no `allowedDependencies` do `ai`, acrescente-o (e a tabela acima).
4. Exceção que o cliente deve entender implementa `ErroDeNegocio` (do `comum`): a mensagem dela volta ao modelo e o turno continua. Qualquer outra exceção é falha técnica e interrompe o turno.
5. A tool só traduz a entrada do modelo (ex.: texto → UUID, com `ArgumentoInvalidoException`); validação de negócio (ex.: quantidade) fica no serviço do domínio.

### Quando evoluir a estrutura

| Sinal | Ação |
|---|---|
| Um módulo precisa expor um subpacote | `@NamedInterface` no subpacote (a `spring-modulith-api` já está no escopo de compilação) |
| O `ai` passa a depender de muitos domínios | Separar as tools num módulo `ferramentas` que depende de `ai` e dos domínios |
| Surge um fluxo assíncrono (ex.: pedido confirmado → notificar) | Eventos do Modulith (`@ApplicationModuleListener`), com o módulo que reage dependendo só do evento |
| Um módulo fica grande demais para entender de uma vez | Dividir em submódulos, cada um com a sua API |
| Um domínio passa a importar `org.springframework.ai` | Regra ArchUnit no `ModulosTest` |

## Stack

- Java 21, Spring Boot 4.2.0 (starters separados no estilo do Boot 4: `spring-boot-starter-webmvc`, `spring-boot-starter-flyway` e os `*-test` correspondentes)
- Spring AI 2.1 (`spring-ai-starter-model-anthropic`): tools com `@Tool`, loop de tool calling pelo `ToolCallingAdvisor` (aqui estendido pelo `LimiteIteracoesAdvisor`) e histórico por cliente com `MessageChatMemoryAdvisor`. pgvector (`spring-ai-starter-vector-store-pgvector`) guarda os trechos da base de conhecimento; não há advisor de RAG: a recuperação é a tool `consultar_base_conhecimento`, chamada quando o modelo decide.
- PostgreSQL (Supabase) + Spring Data JPA (Hibernate) + Flyway para o schema. As migrations vão em `src/main/resources/db/migration`; dados da demo em `src/main/resources/db/demo`. Toda tabela nova no `public` precisa de `ENABLE ROW LEVEL SECURITY` na mesma migration (o `RlsIT` falha se faltar); a `flyway_schema_history` é tratada pelo callback `afterMigrate.sql`.
- Testes de integração com Testcontainers (`pgvector/pgvector:pg17`), via `maven-failsafe-plugin`.
- Pacote base: `app.gestaoIAWpp`

## Arquitetura pretendida (de `docs/contexto.md`)

O sistema tem três camadas: chatbot (interface de conversa), agente de IA (executa ações via tools) e sistema de gestão (fonte da verdade sobre clientes, pedidos, inbox do atendente e handoff). Regras que valem para qualquer código novo:

- **O sistema de gestão precisa funcionar sem a IA.** A IA fica isolada atrás de uma interface (ex.: `AgenteAtendimento`), num monolito modular (ver "Arquitetura: monolito modular").
- Tudo em Java/Spring. Não criar serviço separado em Python.
- Preço e estoque sempre vêm de tools ou do banco, nunca do texto gerado pelo modelo. O carrinho é persistido no banco e manipulado via tools, não guardado só na memória da LLM.
- O bot nunca coleta dados de cartão, só a preferência de forma de pagamento. Um atendente humano valida o pedido inteiro antes do pagamento.
- Usar só a WhatsApp Cloud API oficial (nada de Baileys ou Evolution API). Pela política da Meta, o bot deve se limitar ao escopo da loja.
- O framework de IA é o Spring AI; não adicionar LangChain4j (só um dos dois).

O vocabulário de domínio é em português (pedido, carrinho, atendente, estados como `AGUARDANDO_VALIDACAO`). Mantenha esses nomes no código.
