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

### npm (`frontend/package.json`)

A mesma regra vale para pacotes npm (o registro também recebe nomes plausíveis registrados por atacantes). Antes de declarar um pacote em `frontend/package.json`:

1. **Existe no registro** com nome e versão exatos (falha se não existir):

   ```bash
   npm view <pacote>@<versão> version
   ```

2. **É o pacote certo**: publisher conhecido, repositório de código vinculado, uso relevante, release nos últimos 12 meses. Desconfie de nomes quase iguais aos de pacotes famosos.
3. **Versão exata** no `package.json` (sem `^` nem `~`) e `package-lock.json` commitado.
4. **Sem vulnerabilidades**: `npm audit --audit-level=low` sem achados. Valide o pacote candidato num diretório novo, fora do `frontend/`, antes de tocar no `package.json`:

   ```bash
   d=$(mktemp -d)
   npm --prefix "$d" install --package-lock-only --ignore-scripts --save-exact <pacote>@<versão>
   npm --prefix "$d" audit --audit-level=low
   ```

5. Registre cada pacote novo na seção "Dependências novas" da spec. Se qualquer item falhar, não adicione: pare e pergunte ao humano. Se a resolução de peer dependencies pedir outra versão do mesmo pacote, use a compatível e registre no PR.

O Dependabot também vigia o `/frontend` (ecossistema `npm` no `.github/dependabot.yml`, minors e patches num PR só).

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

Os comandos do painel React (`npm ci`, `npm run dev`, `npm test`, `npm run build`...) rodam dentro de `frontend/` e estão em "Painel do atendente (`frontend/`)".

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
- `empresa/`: `NumeroWhatsapp` + `NumeroWhatsappRepository` (o número de atendimento, `phone_number_id`, aponta para a empresa), `NumeroWhatsappService` (`empresaDoNumero`: devolve o id da empresa do número ativo), `NumeroNaoCadastradoException` e `EmpresaAtual` (a empresa da requisição HTTP de gestão: hoje a do número `simulador.phone-number-id`, via `NumeroWhatsappService`; consulta o banco só até a primeira resposta válida e depois devolve o id guardado, sem guardar a falha `NumeroNaoCadastradoException`; o login vai substituí-la). Todo endpoint REST de gestão pega a empresa daqui, nunca do cliente HTTP.
- `cliente/`: `Cliente` (interna), `ClienteRepository` e `ClienteService` (identifica o cliente por empresa e `user_id`, criando-o com `INSERT ... ON CONFLICT DO NOTHING`). `identificar` e `buscar` devolvem `ClienteResumo` (`id`, `userId`, `telefone`, `nome`, `nomePerfil`), nunca a entidade; `resumos(empresaId, ids)` devolve os resumos em lote (mapa por id, só da empresa), usado pelo `conversa` e pelo `pedido`. A regra do nome de exibição mora em `ClienteResumo.nomeExibido()` (`nome`, senão `nomePerfil`, senão o telefone; texto em branco conta como ausente).
- `produto/`: entidades do catálogo (`Produto`, `Opcao`, `ValorOpcao`, `Variante`: o que se vende é a variante, com preço e estoque próprios), `ProdutoRepository`, `VarianteRepository` (`daEmpresa`, e `baixarEstoque`/`devolverEstoque` como `UPDATE` nativo atômico), exceções e records de domínio. `ProdutoService` (busca por pontuação tolerante a acento e disponibilidade; a regra de negócio dos produtos mora aqui, não nas tools) é a única porta de estoque e de dados de variante para fora do módulo: `buscar`, `consultarDisponibilidade`, `listarVariantes`, `baixarEstoque`, `devolverEstoque`, `resumirVariantes`. Entidades e repositórios são internos.
- `carrinho/`: `Carrinho`, `ItemCarrinho` (guarda só o `varianteId`, sem `@ManyToOne` para `Variante`), `StatusCarrinho`, `CarrinhoRepository` (criação do carrinho `ABERTO` e upsert do item em SQL nativo com `ON CONFLICT`) e `CarrinhoService`: carrinho persistido no banco, no máximo um `ABERTO` por cliente (`idDoAberto(empresaId, clienteId)` devolve o id do carrinho `ABERTO` do cliente na empresa, ou vazio); adicionar baixa o estoque e grava o item na mesma transação, remover devolve, o resumo usa o preço atual da variante. `converter(empresaId, carrinhoId)` passa o carrinho de `ABERTO` a `CONVERTIDO` por `UPDATE` condicional (chamado pelo `finalizar` do pedido na mesma transação; carrinho que não está `ABERTO` é `IllegalStateException`, falha técnica), então o próximo item do cliente cria um carrinho `ABERTO` novo. `abandonar(empresaId, carrinhoId)` (chamado pelo `cancelar` do pedido na mesma transação) passa o carrinho de `CONVERTIDO` a `ABANDONADO` por `UPDATE` condicional, que trava o carrinho antes das variantes, e devolve o estoque de cada item pelo `ProdutoService`; carrinho que não está `CONVERTIDO` é `IllegalStateException` (falha técnica, desfaz o cancelamento). `resumos(empresaId, carrinhoIds)` devolve o `CarrinhoResumo` em lote (mapa por id, qualquer status, só da empresa; carrinhos com os itens e variantes numa consulta cada), usado pelo `pedido`. O reset da demo devolve o estoque dos carrinhos `ABERTO` e `CONVERTIDO` da empresa e apaga todos os carrinhos dela, inclusive os `ABANDONADO`. Estoque e dados de variante vêm da API do `ProdutoService`. `ver(empresaId, clienteId)` recebe a empresa e devolve vazio para carrinho de outra empresa. `CarrinhoController` (API REST de gestão): `GET /api/carrinhos?clienteId=<id>` devolve o carrinho de **um** cliente por chamada, usado pelo detalhe do painel (o card do quadro não mostra carrinho): `clienteId`, quantidade de itens (soma das quantidades), total e itens com nome completo da variante, quantidade, preço unitário e subtotal; cliente sem carrinho `ABERTO` na empresa atual (inclusive o de outra empresa) vem com 0 itens, total 0 e itens vazios; `clienteId` ausente ou malformado devolve 400. As queries nativas de escrita limpam o contexto de persistência (`clearAutomatically`): leia de novo o que precisar depois delas. Depende de `produto`, `empresa` e `comum`.
- `pedido/`: o pedido e as formas de entrega e de pagamento por empresa. `PedidoService` é a API: `resumo(empresaId, id)` (`Optional`: só o pedido da empresa), `consultarFormas(empresaId)` (formas ativas da empresa, cada lista por nome, com `exigeEndereco` na entrega; RN06), `listar(empresaId, status, pagina)` e `detalhe(empresaId, id)` (a lista e o detalhe da aba Pedidos, ver o `PedidoController` abaixo), `validar(empresaId, id, frete)` (RN04/RN05: de `AGUARDANDO_VALIDACAO` a `AGUARDANDO_PAGAMENTO`, gravando `frete` e `valor_total` = itens a preço atual + frete por `UPDATE` condicional do `PedidoRepository`; ordem das checagens 404, 409, 400, `UPDATE`, com 409 também se outro atendente mudou o pedido no meio; não mexe na conversa nem no chamado e não publica evento), `cancelar(empresaId, id)` (RN06/RN08: de `AGUARDANDO_VALIDACAO` a `CANCELADO` por `UPDATE ... RETURNING` condicional do `PedidoRepository`, que devolve o carrinho e o cliente do pedido; o serviço não lê o pedido antes, para o contexto de persistência não guardar o status velho e a releitura do detalhe ver o novo; abandona o carrinho (`CarrinhoService.abandonar`, que devolve o estoque), publica `PedidoCancelado` e devolve o `PedidoDetalhe`; dois cancelamentos simultâneos: um passa, o outro recebe 409 e o estoque volta uma vez só), `concluir(empresaId, id)` (RN07/RN08: de `AGUARDANDO_PAGAMENTO` a `CONCLUIDO`, mesmo padrão, sem mexer no carrinho nem no estoque; publica `PedidoConcluido`); nos dois, sem linha afetada, uma consulta separa 404 de 409 ("Este pedido não está aguardando validação." / "Este pedido não está aguardando pagamento."); `finalizar` (RN01–RN05: só grava o pedido completo com o número sequencial da empresa, converte o carrinho, publica `PedidoFinalizado`, consumido de forma síncrona pelo módulo `conversa`) e `reiniciarDemo(empresaId)` (apaga os pedidos da empresa; os endereços saem pelo `ON DELETE CASCADE`). Entidades `Pedido`, `PedidoEndereco`, `FormaEntrega` e `FormaPagamento` e seus repositórios são internos: os repositórios estendem `Repository` (sem `findById`) e toda leitura filtra por `empresaId` (RN16); cliente, carrinho e formas são ids simples, e o isolamento por empresa é garantido pelas chaves estrangeiras compostas da V6. API: `StatusPedido`, `Endereco`, `NovoPedido`, `PedidoResumo`, `PedidoDetalhe`, `ItemPedido`, `PaginaPedidos`, `PedidoNaLista`, `FormasDisponiveis` (com `FormaEntregaResumo` e `FormaPagamentoResumo`), `PedidoFinalizado`, `PedidoCancelado`, `PedidoConcluido` (eventos `(pedidoId, empresaId, clienteId)`, ouvidos de forma síncrona pelo `conversa`, ADR 0005) e as exceções `PedidoIncompletoException`, `PedidoJaAguardandoValidacaoException`, `PedidoNaoEncontradoException` (404), `StatusPedidoNaoPermiteException` (409) e `FreteInvalidoException` (400), todas `ErroDeNegocio`. O número do pedido é sequencial por empresa, começa em 1 e é único na empresa (`UNIQUE (empresa_id, numero)`): vem de um contador próprio por empresa, incrementado atomicamente (`UPDATE ... RETURNING`) no `finalizar`; o reset da demo apaga os pedidos mas não zera o contador, e um rollback depois de gerar o número deixa um buraco (aceito). `PedidoResumo` ganha o `numero`. `PedidoController` (API REST de gestão): `GET /api/pedidos?status=&pagina=` devolve `PaginaPedidos` (`pedidos`, `pagina`, `totalPedidos`; 10 por página, páginas a partir de 0, do `criado_em` mais recente para o mais antigo e, no empate, `numero` maior primeiro; sem `status` (ou vazio) traz todos; página além do fim é lista vazia com o total; `status` fora do enum ou `pagina` negativa ou não numérica, 400); cada `PedidoNaLista` tem `id`, `numero`, `cliente` (nome de exibição), `quantidadeItens` (soma das quantidades), `total`, `status` e `criadoEm`, com carrinhos e clientes lidos em lote. `GET /api/pedidos/{id}` devolve o `PedidoDetalhe` da empresa atual: os campos de antes (`id`, `numero`, `status`, `formaEntrega`, `formaPagamento`) mais `exigeEndereco`, `endereco` (nulo na retirada), `cliente`, `criadoEm`, `itens` (`ItemPedido`: `varianteId`, `nome` completo da variante, `precoUnitario`, `quantidade`, `subtotal`), `quantidadeItens`, `subtotalItens`, `frete` e `total`. Os itens vêm do carrinho do pedido, a preço atual da variante; `total` é o `valor_total` gravado (coluna da V10, preenchida na validação) e, antes dela, o `subtotalItens`. Pedido inexistente ou de outra empresa devolve 404 com `{"erro": ...}` (sem revelar que existe) e id malformado, 400. O front de Atendimentos só chama o detalhe ao abrir uma conversa com `pedidoId`. `POST /api/pedidos/{id}/validar` com `{frete}` (obrigatório na entrega que exige endereço, proibido na retirada, de 0,00 a 99.999,99 com até 2 casas) devolve 200 com o `PedidoDetalhe`; 404 com `{"erro": ...}`, 409 se o pedido não aguarda validação e 400 para frete inválido, corpo malformado ou id malformado. `POST /api/pedidos/{id}/cancelar` e `POST /api/pedidos/{id}/concluir` (sem corpo) devolvem 200 com o `PedidoDetalhe`; 404 com `{"erro": ...}` (inexistente ou de outra empresa), 409 se o status não permite a ação e 400 para id malformado. `finalizar` converte o carrinho (`CarrinhoService.converter`) na mesma transação (RN10). `PedidoResumo` continua sendo o retorno do `finalizar` e de `resumo`. Depende de `carrinho`, `cliente`, `empresa` e `comum`.
- `conhecimento/`: a base de conhecimento (RAG) da loja. `ConhecimentoService` é a API: `cadastrar` (valida RN06, divide o Markdown por seção com o `DivisorDeTrechos`, grava o `DocumentoLoja` e os trechos com embedding na mesma transação), `listar` e `apagar` (documento e trechos) por empresa, e `buscar` (busca híbrida filtrada por `empresaId`: `candidatos` junta, por RRF, os 20 mais próximos do `PgVectorStore` (sem corte de similaridade) e os 20 da `BuscaLexical` (full-text nativo do Postgres, OR dos termos, sem acento, radical do português); o `VoyageReranker` dá a nota de cada candidato e voltam até `top-k` trechos com nota ≥ `corte-relevancia`, da maior para a menor; `top-k`, `candidatos`, `rrf-k`, `corte-relevancia` e o bloco `rerank` ficam no `ConhecimentoProperties`, e `similaridade-minima` não existe mais). Os trechos ficam no `PgVectorStore` do Spring AI, na tabela `trecho_documento` (migration V4; a V5 acrescenta a coluna gerada `busca_texto` e o índice GIN da busca lexical). O embedding vem da Voyage AI pelo `VoyageEmbeddingModel` (nosso `EmbeddingModel` sobre `RestClient`: `voyage-4-lite`, 1024 dimensões, lotes, timeouts de conexão e leitura e até 2 retentativas em 429, 5xx e timeout, tudo configurável no bloco `conhecimento.embedding`). Exceções `DocumentoInvalidoException`, `DocumentoNaoEncontradoException` e `PerguntaInvalidaException` implementam `ErroDeNegocio`; `FalhaEmbeddingException` e `FalhaRerankException` são falhas técnicas. Entidade, repositório, `DivisorDeTrechos`, `VoyageEmbeddingModel`, `VoyageReranker`, `NotaRelevancia` e `BuscaLexical` são internos. O rerank usa a mesma URL base e a mesma chave do embedding (`conhecimento.embedding`), com o modelo `rerank-3-lite` e timeouts e retentativas próprios no bloco `conhecimento.rerank`. Decisão da busca híbrida: `docs/adr/0004-busca-hibrida-full-text-nativo-e-rerank-voyage.md`. `prepararArquivo` e `prepararTexto` (extração e estruturação do texto antes do cadastro), a tool `consultar_base_conhecimento` (em `ai/tools/`) e as regras no prompt já existem; os endpoints e a seção da página ficam no `simulador`. Decisão de usar o Spring AI no módulo: `docs/adr/0003-modulo-conhecimento-usa-spring-ai.md`.
- `conversa/`: a conversa de cada cliente com a loja, as mensagens e o chamado ao atendente. `ConversaService` é a API: `registrarMensagemDoCliente` (grava, devolve o `EstadoConversa` e publica `NOVA_MENSAGEM` em qualquer estado, com `chamadoId` nulo se não há chamado aberto), `registrarRespostaDoBot`, `chamarAtendente` (único jeito de abrir um chamado, RN07: reaproveita o aberto da conversa; sem efeito em `HUMANO`: não muda o estado, não abre nem atualiza chamado, não publica evento), `aoFinalizarPedido` (listener **síncrono** de `PedidoFinalizado`, na mesma transação de quem publica: se falhar, o pedido também é desfeito; ADR `docs/adr/0005-eventos-que-nao-podem-se-perder-sao-sincronos.md`), `chamadosAbertos`, `quadro(empresaId, desde)` (as conversas da empresa em três colunas: `AGUARDANDO_HUMANO` e `HUMANO` todas, `BOT` só com mensagem do cliente nas últimas 24h, `ENCERRADA` nunca; ordem das três colunas pela última mensagem da conversa (de qualquer autor), da mais recente para a mais antiga, e sem mensagem por último; nome de exibição pelo `ClienteService.resumos`), `detalhe(empresaId, conversaId)` (`Optional`, enxuto, em 2 consultas: a conversa e o chamado `ABERTO` ou `ATENDIDO` mais recente, este com os motivos no mesmo `SELECT`; devolve `conversaId`, `estado`, `pedidoId`, `motivos` e `chamadoCriadoEm`, sem nome, telefone nem mensagens, que o card do quadro já tem; sem chamado, motivos vazios e pedido e data nulos), `assumir(empresaId, conversaId)`, `aoCancelarPedido` e `aoConcluirPedido` (listeners **síncronos** de `PedidoCancelado` e `PedidoConcluido`, na transação da ação: lêem a conversa do cliente com trava, devolvem-na de `HUMANO`/`AGUARDANDO_HUMANO` a `BOT` (`ConversaRepository.devolverAoBot`, `UPDATE ... RETURNING`; em `BOT` fica como está) e encerram os chamados `ABERTO`/`ATENDIDO` da conversa (`ChamadoRepository.encerrarDaConversa`, `UPDATE ... RETURNING`, status `ENCERRADO`); se algo mudou, publicam `CHAMADO_ENCERRADO` com o id do último chamado encerrado (nulo se nenhum), senão nenhum evento; falha do listener desfaz a ação inteira; um novo `chamarAtendente` depois abre chamado novo) e `reiniciarDemo(empresaId)` (roda antes do reset do pedido, porque o chamado referencia o pedido). `assumir` só vale de `AGUARDANDO_HUMANO`: numa transação, 2 comandos `UPDATE ... RETURNING`: o da conversa para `HUMANO` (filtra por empresa e estado, então dois cliques não assumem duas vezes; devolve o `cliente_id`) e o do chamado `ABERTO` para `ATENDIDO` (devolve o id); só se o primeiro não afeta linha uma consulta separa 404 de 409. Publica `CONVERSA_ASSUMIDA` (com `chamadoId`); conversa inexistente ou de outra empresa lança `ConversaNaoEncontradaException` (404) e a que não está aguardando, `ConversaNaoAguardaAtendenteException` (409, "Esta conversa não está aguardando atendente"), ambas `ErroDeNegocio`. O `pedidoId` do card é o do chamado mais recente da conversa que não está `ENCERRADO` (`ABERTO` ou `ATENDIDO`), nulo sem chamado, só com chamado encerrado ou sem pedido; `maisRecenteDaConversa`, do detalhe, também ignora o `ENCERRADO`. API: `EstadoConversa`, `MotivoChamado`, `ChamadoResumo`, `Quadro`, `ConversaNoQuadro`, `ConversaDetalhe`, `UltimaMensagem`, `AutorMensagem` (público, vai na `UltimaMensagem`), `EventoAtendimento` e `TipoEventoAtendimento` (`CHAMADO_ABERTO`, `CHAMADO_ATUALIZADO`, `NOVA_MENSAGEM`, `CONVERSA_ASSUMIDA`, `CHAMADO_ENCERRADO`); `EventoAtendimento` é publicado e o `CanalAtendimento` (também do `conversa`, movido do `simulador`) o consome depois do commit. Entidades `Conversa`, `MensagemConversa` e `Chamado` e seus repositórios são internos: os repositórios estendem `Repository` (sem `findById`) e toda leitura filtra por `empresaId`; o isolamento por empresa é garantido pelas chaves estrangeiras compostas (ADR `docs/adr/0006-isolamento-por-empresa-no-dominio-e-no-banco.md`). Depende de `pedido`, `cliente`, `empresa` e `comum`.
  - `ConversaController` (API REST de gestão; a empresa vem do `EmpresaAtual`, sem autenticação, só na demo): `GET /api/conversas` devolve `{aguardandoHumano: [], humano: [], bot: []}` (cada card: `conversaId`, `estado`, `clienteId`, nome de exibição, telefone, última mensagem com autor `CLIENTE`/`BOT`/`ATENDENTE` e data, nula se não há mensagem, e `pedidoId`); `GET /api/conversas/{conversaId}` devolve o detalhe enxuto (os 5 campos acima, sem chamado `ENCERRADO`) ou 404; `POST /api/conversas/{conversaId}/assumir` devolve 204, 404 ou 409; `GET /api/conversas/eventos` (`text/event-stream`) inscreve o cliente no `CanalAtendimento`; `GET /api/chamados` devolve os chamados abertos (`ChamadoResumo`: motivos, cliente e pedido; é o antigo `/api/simulador/atendimento/chamados`, mesmo corpo). Erros com corpo `{"erro": ...}`; id malformado no caminho ou no parâmetro devolve 400. O card mostra só a conversa: o `pedidoId` serve ao painel lateral, que busca o pedido em `GET /api/pedidos/{id}` (se a conversa tem pedido) ou o carrinho do cliente em `GET /api/carrinhos?clienteId=` (se não tem), um por vez; o quadro não chama nenhum dos dois.
  - `CanalAtendimento` guarda um `SseEmitter` (timeout de 30 min) por inscrito, agrupados por empresa, e escuta `EventoAtendimento` com `@TransactionalEventListener(AFTER_COMMIT)` (nada sai se a transação reverte): envia só aos inscritos da empresa do evento, na thread de quem publicou, e remove o inscrito cujo envio falha sem afetar a operação (RN11, melhor esforço). Cada evento sai nomeado pelo tipo (`SseEmitter.event().name(tipo)`), e o SSE só avisa: a tela recarrega pelos `GET` (fonte da verdade); evento perdido (reconexão, timeout) se recupera por eles. A inscrição envia um comentário SSE inicial (`conectado`) porque o Spring só envia os cabeçalhos no primeiro `send`. Envio assíncrono, heartbeat e várias instâncias ficam para a #65. Teste manual sem painel: `curl -N http://localhost:8080/api/conversas/eventos` num terminal enquanto se conversa pelo simulador.
- `ai/`: `AgenteAtendimento` (a porta da IA); `AgenteSpringAi` (monta o `ChatClient` com os advisors e roda o turno: memória por cliente, snapshot/restauração em caso de falha, fallback); `LimiteIteracoesAdvisor` (o `ToolCallingAdvisor` com teto de chamadas à API); `RegistroTurno` (iterações do turno e o desfecho de cada tool); `ToolCallbackMonitorado` (decorator package-private que o `AgenteSpringAi` monta em volta de `tools.callbacks()`: classifica o desfecho de cada tool, registra no `RegistroTurno` e devolve ao modelo a mensagem do erro de negócio, ou lança `FalhaTecnicaNaToolException` e interrompe o turno em falha técnica); `StatusTool` (`OK`, `ERRO_NEGOCIO`, `FALHA_TECNICA`, `NAO_EXECUTADA`); `ToolRegistry` (junta os `AgentTool` na ordem do `@Order`); `AgentTool` (interface marcadora das tools); `ContextoTool` (lê `empresaId` e `clienteId` do `ToolContext`); `AgenteResponse` (`texto`, `iteracoes`, `fallback`: verdadeiro quando o turno caiu no fallback), `IteracaoTurnoResponse` e `ToolPedidaResponse` (`nome`, `entradaJson`, `status`, `erro`) na raiz (API do módulo). `ai/tools/`: `ProdutoTool` (`consultar_produto`, `consultar_estoque`), `CarrinhoTool`, `ConhecimentoTool` (`consultar_base_conhecimento`), `PedidoTool` (`consultar_formas_entrega_pagamento`, `finalizar_pedido`) e `AtendenteTool` (`chamar_atendente`), adaptadores do `ProdutoService`, do `CarrinhoService`, do `ConhecimentoService`, do `PedidoService` e do `ConversaService`; `IdVariante` e `IdForma` (texto do modelo → UUID da variante e da forma de entrega/pagamento, lançam `ArgumentoInvalidoException`, que implementa `ErroDeNegocio`); `ai/tools/dto/`: as respostas das tools. Guia em "Como criar uma tool"; prompt em `src/main/resources/prompts/sistema-atendimento.txt`. A memória de conversa de um cliente fica no `ChatMemory` compartilhado durante o turno; qualquer código futuro que limpe a memória de um cliente (handoff, `ENCERRADA`, expiração) precisa segurar o lock desse cliente (como o `responder` faz). O reset do simulador hoje não segura, o que é aceito na demo.
- `atendimento/`: `AtendimentoService.processarMensagem(phoneNumberId, userId, telefone, texto)`, entrada agnóstica de canal (o futuro webhook do WhatsApp chama o mesmo serviço): resolve número → empresa (via `NumeroWhatsappService`) → cliente, grava a mensagem do cliente na conversa e, se a conversa está em `BOT`, chama o agente com `empresaId` e `clienteId`; em `AGUARDANDO_HUMANO` responde a `MENSAGEM_AGUARDANDO_ATENDENTE` fixa, sem chamar o agente; em `HUMANO` o bot fica calado: não chama o agente, não grava resposta e devolve `AgenteResponse` com texto nulo, iterações vazias e `fallback` falso (a página do simulador não desenha bolha para texto nulo). Se `AgenteResponse.fallback` é verdadeiro, abre um chamado `FALHA_TECNICA`. Toda resposta gravada é do `BOT`. Depende de `conversa`.
- `simulador/`: endpoints REST `/api/simulador/*` (`/mensagens`, `/estado` com o carrinho e as variantes, `/reset`, que roda nesta ordem: o agente, `ConversaService.reiniciarDemo`, `PedidoService.reiniciarDemo` e o reset do carrinho) e a página `src/main/resources/static/index.html`. Usa o número `simulador.phone-number-id` do seed e `user_id = "BR.SIM" + telefone só com dígitos`. Chama `NumeroWhatsappService` e recebe `ClienteResumo`. Só a demo mora aqui: os endpoints `/api/simulador/atendimento/*` deixaram de existir (agora são `/api/conversas/eventos` e `/api/chamados`, no `conversa`).
  - Base de conhecimento (a empresa vem de `simulador.phone-number-id`): `POST /api/simulador/conhecimento/extracoes` (multipart, parte `arquivo`; ou JSON `{texto}`) devolve `{texto, aviso}`; `POST /conhecimento/documentos` (JSON `{titulo, texto, origem}`) devolve 201; `GET /conhecimento/documentos`; `DELETE /conhecimento/documentos/{id}` devolve 204. A página tem a seção "Base de conhecimento": enviar arquivo ou colar texto, revisar o texto preparado com o aviso, título, cadastrar, listar e apagar.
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
| `carrinho` | `produto`, `empresa`, `comum` | carrinho persistido; reserva estoque pela API do produto; `GET /api/carrinhos` |
| `pedido` | `carrinho`, `cliente`, `empresa`, `comum` | pedido completo (com número sequencial por empresa) e formas de entrega/pagamento por empresa; `GET /api/pedidos` e `GET /api/pedidos/{id}` |
| `conversa` | `pedido`, `cliente`, `empresa`, `comum` | conversa por cliente, mensagens, chamado ao atendente, assumir, volta ao bot e encerra o chamado ao cancelar/concluir pedido, quadro, `CanalAtendimento` (SSE); `/api/conversas` e `/api/chamados` |
| `conhecimento` | `comum` | base de conhecimento (RAG): documentos da loja, trechos e busca por embedding |
| `ai` | `produto`, `carrinho`, `pedido`, `conversa`, `conhecimento`, `comum` | agente, advisor, registry e as tools de produto, carrinho, conhecimento, pedido e atendente (`ai/tools/`) |
| `atendimento` | `empresa`, `cliente`, `conversa`, `ai` | entrada agnóstica de canal |
| `simulador` | todos os outros | interface da demo (REST `/api/simulador/*` + página) |

Regra fixa: `empresa`, `cliente`, `produto`, `carrinho`, `pedido` e `conversa` (os módulos de gestão) nunca dependem de `ai`, `atendimento` ou `simulador`. Eles também não importam `org.springframework.ai`. Exceção declarada: `conhecimento` pertence ao lado da IA e importa `org.springframework.ai` (`VectorStore`, `EmbeddingModel`; ADR 0003), mas continua sem depender de `ai`, `atendimento` e `simulador`. O Modulith não cobre biblioteca externa, então essa parte vale na review.

Convenção dos endpoints REST de gestão (painel do atendente): cada endpoint fica no módulo dono do dado (`conversa`, `carrinho`, `pedido`); não existe módulo `painel` agregador, e o `simulador` continua só com a demo. A empresa do endpoint vem do `EmpresaAtual` (módulo `empresa`), nunca do cliente HTTP; toda leitura e o `assumir` filtram por `empresaId`. Cada controller chama só o serviço do seu módulo, e o quadro só chama `GET /api/conversas`: o card mostra só a conversa. Pedido (`GET /api/pedidos/{id}`, pelo `pedidoId`) e carrinho (`GET /api/carrinhos?clienteId=`) só entram no painel lateral do detalhe, o pedido se a conversa tem `pedidoId` e, senão, o carrinho.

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

## Painel do atendente (`frontend/`)

Front do atendente em Vite + React + TypeScript, no mesmo repositório (decisão: `docs/adr/0007-painel-em-react-no-mesmo-repositorio.md`; vocabulário: `GLOSSARY.md`). Spec: `docs/specs/2026-12-15-painel-kanban-atendimentos.md`. O backend não serve o build: o front roda à parte e conversa com a API pelos endpoints de gestão (`/api/conversas` no quadro; `/api/carrinhos` e `/api/pedidos/{id}` no detalhe).

- **Tokens do Doop**: cores, fontes, tamanhos, raios e espaçamentos só por variáveis de `frontend/src/styles/tokens.css` (exportado dos tokens do protótipo, canvas `LbzmZ7XI1L`). Nenhuma cor literal nem espaçamento em `px` fora dele: o `tokens.test.ts` varre o CSS do `src/`, e a regra `no-restricted-syntax` do ESLint barra cor literal e `style` inline no TS/TSX.
- **Componentes** em `src/components/`, com os nomes do protótipo e CSS Module próprio: `Sidebar`, `NavItem`, `PageHeader`, `KanbanColumn`, `KanbanCard`, `Avatar`, `Badge`, `Button`. O `src/App.tsx` guarda a tela atual em estado React (sem router: Atendimentos e Pedidos) e monta a `Sidebar` com um `NavItem` por tela; as páginas (`src/pages/AtendimentosPage.tsx` e `PedidosPage.tsx`) não montam a `Sidebar` e só existem montadas enquanto são a tela atual. A formatação do tempo relativo e da data do pedido ("hoje 10:14" / "16/12 18:02") fica em `src/dominio/formatacao.ts`.
- **Hooks** em `src/hooks/`: `useQuadro` (só `GET /api/conversas`: não chama `GET /api/pedidos` nem `GET /api/carrinhos`; expõe `quadro`, `erro`, `recarregar`, `assumirLocal` e `desfazerAssumir`; falha mantém o último quadro; nunca há duas cargas ao mesmo tempo: pedidos que chegam durante uma carga viram **uma** carga depois dela; `assumirLocal` mostra a conversa no topo de `HUMANO` antes do servidor responder e a mudança some quando uma carga já a traz fora de `AGUARDANDO_HUMANO`), `useDetalhe` (recebe o **card** selecionado e busca em paralelo, cada seção com carga e erro próprios: o chamado, por `GET /api/conversas/{id}`, e o pedido, por `GET /api/pedidos/{id}`, se o card tem `pedidoId`, senão o carrinho, por `GET /api/carrinhos?clienteId=`, nunca os dois; expõe `chamado`, `complemento` e `recarregar`; descarta a resposta atrasada de outra conversa; 404 do chamado chama o callback de conversa sumida), `useAssumir` (o `POST /api/conversas/{id}/assumir`, otimista: aplica no clique; 204 não busca nada; qualquer falha desfaz, no 409 mostra o `erro` do corpo e recarrega o quadro, no 404 fecha o painel e recarrega o quadro, em outra falha só mostra a mensagem genérica; um POST em andamento bloqueia outro clique), `useEventosPainel` (a conexão SSE; entrega ao `aoEvento` o `tipo` e o `clienteId` lido do corpo JSON do evento, nulo se o corpo falta ou não é legível) e `useAgora` (relógio de 1 min, para o "há N min" dos cards andar sozinho). O cliente `fetch` fica em `src/api/api.ts`, os tipos em `src/api/tipos.ts`.
- **Aba Pedidos** (spec `docs/specs/2026-12-17-aba-pedidos.md`; a API vem do módulo `pedido`): `PedidosPage` tem as abas Todos / A validar / A pagar / Concluídos / Cancelados (`Segmented`), a tabela (`PedidoRow`: Pedido, Cliente, Itens, Total, Estado, Criado), o rodapé "11–20 de 37" com Anterior/Próxima (10 por página, páginas a partir de 0) e o `PainelPedido` (380 px, só leitura: `InfoRow`, `CartItem`, `ResumoTotal`, sem botões de ação). `usePedidos(status, pagina)` busca `GET /api/pedidos?pagina=&status=` (sem `status` para Todos) e `usePedidoSelecionado(id, aoNaoEncontrado)` busca `GET /api/pedidos/{id}`; os dois usam o `useSecao` (a chave identifica a busca, resposta atrasada de outra chave é descartada, falha mantém os dados da mesma chave), o mesmo do `useDetalhe`. Trocar de aba volta à página 1 e mantém o painel aberto; 404 do detalhe fecha o painel e recarrega a lista. A aba **não abre SSE** (a lista só recarrega pelas ações do próprio painel).
- **Contrato SSE**: `GET /api/conversas/eventos` manda eventos **nomeados** pelo `TipoEventoAtendimento` (`CHAMADO_ABERTO`, `CHAMADO_ATUALIZADO`, `NOVA_MENSAGEM`, `CONVERSA_ASSUMIDA`, `CHAMADO_ENCERRADO`; este sai depois do cancelar ou do concluir do pedido, e o front só passa a ouvi-lo no ticket das ações da aba Pedidos). O `onmessage` do `EventSource` só pega evento sem nome, então o hook usa `addEventListener` por nome. Qualquer evento recarrega o quadro; o painel (chamado e pedido/carrinho) só recarrega quando o `clienteId` do evento é o da conversa aberta e o tipo não é `CONVERSA_ASSUMIDA` (o assumir não muda chamado, pedido nem carrinho, e o painel já mostra `HUMANO`). A reabertura da conexão depois de uma queda (`error` seguido de `open`) recarrega o quadro e o painel aberto, porque o evento perdido só volta pelo `GET`.
- **Painel lateral fixo** (`PainelLateral`): sempre montado, com 380 px e borda à esquerda, então o quadro nunca muda de largura. Sem seleção mostra "Selecione um atendimento para ver os detalhes". Com seleção, o topo (nome, telefone e estado) vem do **card do quadro atual** e aparece no clique, sem busca; cada seção (chamado e pedido/carrinho) mostra "Carregando…" até a sua resposta ou a mensagem de falha de carga, sem afetar a outra nem o topo. O painel não mostra a última mensagem do cliente (o card já mostra). Se o card selecionado some do quadro recarregado, a seleção se desfaz e o painel volta ao estado vazio. O botão fechar (×) existe com qualquer seleção, limpa a seleção e volta ao estado vazio; o Assumir fica num rodapé fixo, só quando o card está em `AGUARDANDO_HUMANO`. A área principal tem fundo `--color-surface` e as colunas são blocos `--color-sunken`. Card, item do menu, Assumir e fechar têm `:hover` só com tokens (o `tokens.test.ts` confere que os CSS Modules têm a regra).
- **Comandos** (dentro de `frontend/`; Node 22):

  ```bash
  npm ci                  # instala exatamente o package-lock.json
  npm run dev             # Vite em modo dev; o proxy manda /api para http://localhost:8080 (suba o backend antes)
  npm run lint            # ESLint, sem erro
  npm test                # Vitest + Testing Library (vitest run)
  npm run test:coverage   # testes com cobertura (v8); falha abaixo de 80% de linha ou de branch (vitest.config.ts)
  npm run build           # tsc + vite build
  ```

- **Qualidade**: os limites de cobertura do `vitest.config.ts` seguem a mesma proibição de baixar limites do backend. O job `frontend` do `.github/workflows/ci.yml` (Node 22, `working-directory: frontend`) roda `npm ci`, lint, `npm run test:coverage` e build; não usa secrets, então roda também em PR de fork. O Sonar não analisa o TypeScript (configuração do humano). Dependências: regra npm em "Dependências (validação obrigatória)".
- **O que ainda não existe**: login e identidade do atendente; outras telas e layout para menos de 1280 px; empacotar o build no jar.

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
