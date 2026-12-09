# Busca híbrida com RRF e reranker na base de conhecimento
Status: aprovada (2026-12-08); emenda aprovada em 2026-12-08: avaliação da busca cancelada, modelo `rerank-3-lite` e corte 0,5 fixos (ver "Emenda de 2026-12-08")

## Problema e objetivo
A consulta à base de conhecimento usa só busca vetorial (cosseno, top 4, corte fixo de 0,5). Ela erra em termos exatos (cupom `VOLTA15`, siglas, números, tamanhos), e o corte de 0,5 não é uma medida de relevância calibrada: pergunta boa com cosseno 0,48 vira "não tenho essa informação", e trecho do mesmo assunto que não responde passa.

Esta feature troca a busca por **híbrida** (vetorial + lexical, fundidas por **Reciprocal Rank Fusion**) seguida de um **reranker** da Voyage com corte por nota. O agente, a tool e o formato da resposta não mudam: muda só quais trechos chegam ao modelo.

## Emenda de 2026-12-08
Decisão do humano depois da aprovação: a avaliação da busca (antes e depois, com a Voyage real) foi **cancelada**. O limite de requisições da conta gratuita da Voyage tornou a execução lenta demais, e o `rerank-2.5` não tem tokens grátis (o "Impacto" da versão aprovada dizia que tinha). Consequências:
- As regras RA01 a RA10, os critérios CA16 a CA19, o fluxo "Avaliação da busca" e as decisões D02, D11, D15 e D16 deixam de valer (ficam riscados abaixo, como registro).
- O modelo padrão do reranker passa a ser `rerank-3-lite` (200 milhões de tokens grátis). O português entra na avaliação multilíngue da Voyage, mas não foi medido neste projeto (D09). As notas do `rerank-3` são calibradas na mesma distribuição do `rerank-2.5`, segundo a Voyage.
- O corte de relevância fica em 0,5, sem calibração, ajustável em `conhecimento.busca.corte-relevancia` (D10).
- O ticket da avaliação (#53), o PR #58 e o ticket da remoção (#56) foram fechados sem merge; o #55 não depende mais do #53.

Esta spec **substitui a RN12 e o CA13** da spec `docs/specs/2026-11-30-rag-base-conhecimento.md` (top K e similaridade mínima). O resto daquela spec continua valendo.

## Fora do escopo
- BM25 de verdade (`pg_search`, `pg_textsearch`): o Supabase não oferece. Um experimento comparando o BM25 com o full-text nativo pode virar uma issue separada (D14).
- Avaliação das **respostas** do agente (issue #19). Aqui só se mede a recuperação de trechos.
- Timeout curto do embedding na consulta (issue #49).
- Coluna `empresa_id` com FK em `trecho_documento`: o isolamento segue pelo `empresaId` do metadata.
- Estratégia de busca configurável (vetorial / híbrida / híbrida + rerank) e botão para desligar o reranker (D07).
- Piso de cosseno antes do reranker.
- Tolerância a erro de digitação (`pg_trgm`) e sinônimos no lado lexical.
- Mudança na tool `consultar_base_conhecimento`, no prompt de sistema, no `TrechoEncontrado` e no cadastro de documentos.
- Avaliação da recuperação com a Voyage real, antes e depois (cancelada na emenda de 2026-12-08).

## Fluxos

### Consulta pela tool, dentro do turno (substitui o fluxo "Consulta" da spec do RAG)
```mermaid
flowchart TD
    A[Modelo pede consultar_base_conhecimento pergunta] --> B{Pergunta em branco?}
    B -- sim --> EN[ERRO_NEGOCIO: modelo recebe a mensagem e o turno segue]
    B -- não --> C[Embedding da pergunta na Voyage<br/>input_type=query]
    C -- falha --> FT[FALHA_TECNICA: fallback do turno, memória restaurada]
    C -- ok --> V[Candidatos vetoriais: 20 mais próximos por cosseno<br/>filtro empresaId, sem corte]
    C -- ok --> L[Candidatos lexicais: 20 com maior ts_rank_cd<br/>OR dos termos, sem acento, radical do português<br/>filtro empresaId]
    V -- falha do banco --> FT
    L -- falha do banco --> FT
    V --> F[RRF k=60: soma 1/k+posição de cada lista<br/>trecho repetido entra uma vez]
    L --> F
    F --> G{Algum candidato?}
    G -- não --> VZ[OK, lista vazia: 'não tenho essa informação']
    G -- sim --> R[Rerank na Voyage: pergunta + texto de cada candidato]
    R -- 429, 5xx ou timeout --> RR{Resta retentativa?}
    RR -- sim --> R
    RR -- não --> FT
    R -- 4xx ou resposta incoerente --> FT
    R -- ok --> K{Algum candidato com nota >= corte?}
    K -- não --> VZ
    K -- sim --> OK[OK: até 4 trechos com nota >= corte<br/>da maior nota para a menor]
```

### ~~Avaliação da busca (sob demanda, fora do verify e do CI)~~ (cancelada na emenda de 2026-12-08)
```mermaid
flowchart TD
    A[Humano roda o comando da avaliação<br/>Docker + VOYAGE_API_KEY no .env] --> B{Chave e Docker disponíveis?}
    B -- não --> E1[Falha com mensagem clara, nada medido]
    B -- sim --> C[Testcontainers + pgvector com as migrations]
    C --> D[Cadastra os documentos da Loja Demo e da segunda loja<br/>pelo ConhecimentoService, embedding real]
    D -- falha da Voyage --> E2[Falha: execução sem resultado]
    D --> P[Para cada pergunta do conjunto: busca e mede posição e tempo]
    P --> X{Algum trecho da outra loja devolvido?}
    X -- sim --> E3[Falha: vazamento entre lojas, com as perguntas afetadas]
    X -- não --> W[Grava docs/avaliacao/resultados/AAAA-MM-DD-rotulo.md<br/>tabela + detalhe por pergunta]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class ConhecimentoService {
        +buscar(UUID empresaId, String pergunta) List~TrechoEncontrado~
        ~candidatos(UUID empresaId, String pergunta) List~Document~
    }
    class BuscaLexical {
        ~buscar(UUID empresaId, String pergunta, int limite) List~Document~
    }
    class VoyageReranker {
        ~reordenar(String pergunta, List~String~ textos) List~NotaRelevancia~
    }
    class NotaRelevancia {
        <<record>>
        int indice
        double nota
    }
    class FalhaRerankException
    class ConhecimentoProperties {
        Busca busca
        Rerank rerank
    }
    class VectorStore {
        <<interface>>
    }
    ConhecimentoService --> VectorStore : candidatos vetoriais
    ConhecimentoService --> BuscaLexical : candidatos lexicais
    ConhecimentoService --> VoyageReranker
    VoyageReranker --> NotaRelevancia
    VoyageReranker ..> FalhaRerankException
    BuscaLexical --> JdbcTemplate
```

### Sequência do fluxo principal
```mermaid
sequenceDiagram
    ConhecimentoTool->>ConhecimentoService: buscar(empresaId, pergunta)
    ConhecimentoService->>VectorStore: similaritySearch(top 20, sem corte, filtro empresaId)
    VectorStore-->>ConhecimentoService: candidatos vetoriais (em ordem)
    ConhecimentoService->>BuscaLexical: buscar(empresaId, pergunta, 20)
    BuscaLexical-->>ConhecimentoService: candidatos lexicais (em ordem)
    ConhecimentoService->>ConhecimentoService: fusão RRF (candidatos)
    ConhecimentoService->>VoyageReranker: reordenar(pergunta, textos dos candidatos)
    VoyageReranker-->>ConhecimentoService: nota de cada candidato
    ConhecimentoService-->>ConhecimentoTool: até 4 TrechoEncontrado com nota >= corte
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `ConhecimentoService` | `buscar` junta os candidatos vetoriais e lexicais por RRF (`candidatos`, package-private), pede o rerank e aplica corte e top K. | domínio (`conhecimento`) | existente, alterada |
| `BuscaLexical` | Busca full-text em `trecho_documento` com `JdbcTemplate`: OR dos termos da pergunta, filtro `empresaId`, ordem por `ts_rank_cd`, limite. | infraestrutura interna | nova (package-private) |
| `VoyageReranker` | Cliente HTTP do `POST /rerank` da Voyage com `RestClient`, timeouts e retentativas próprios; devolve a nota de cada texto pelo `index`. | infraestrutura interna | nova (package-private) |
| `NotaRelevancia` | Par índice do texto enviado + nota do reranker. | infraestrutura interna | nova (package-private) |
| `FalhaRerankException` | Falha técnica do rerank (HTTP, rede, resposta incoerente); não implementa `ErroDeNegocio`. | domínio (`conhecimento`) | nova (pública, como `FalhaEmbeddingException`) |
| `ConhecimentoProperties` | `Busca` ganha `candidatos`, `rrfK` e `corteRelevancia` e perde `similaridadeMinima`; novo bloco `Rerank`. | configuração | existente, alterada |
| Migration nova (versão reservada nos tickets) | Liga o `unaccent`, cria a configuração `portugues_sem_acento`, a coluna gerada `busca_texto` e o índice GIN. | banco | nova |

### Patterns
Nenhum: solução simples atende. A fusão RRF é um método privado do `ConhecimentoService`; o reranker é uma classe concreta, substituída nos testes de integração por `@MockitoBean` (nenhum teste chama a Voyage), sem interface própria.

### Dependências novas
Nenhuma. O rerank usa o `RestClient` do Spring, como o `VoyageEmbeddingModel`; o `unaccent` é extensão contrib do Postgres, disponível no Supabase (1.1) e na imagem `pgvector/pgvector:pg17`.

### Reuso
- `VoyageEmbeddingModel`: mesmo jeito de montar o `RestClient` (fábrica JDK com timeouts), a política de retentativa (`RetryPolicy` com multiplicador 3 e o predicado de 429, 5xx e I/O) e a tradução de erro sem chave nem corpo.
- `conhecimento.embedding.url` e `conhecimento.embedding.api-key`: o rerank usa a mesma URL base e a mesma chave.
- `PgVectorStore` (`VectorStore`): continua dando os candidatos vetoriais e o filtro por `empresaId`.
- `EmbeddingModelFalso` e `TestcontainersConfiguration` nos testes de integração.
- O texto gravado de cada trecho já começa com `"<título> > <seção>"`: é ele que vai ao reranker, sem montar texto novo.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Ordem do trabalho | tudo junto; avaliação primeiro | ~~avaliação primeiro~~ reranker e configuração primeiro, depois híbrida + RRF + rerank no `buscar` (emenda: sem avaliação) | O reranker é testável sozinho e destrava a busca | sim |
| D02 | ~~Onde a avaliação roda~~ | — | cancelada na emenda | — | — |
| D03 | Motor lexical | full-text nativo; `pg_search` (BM25) | full-text nativo (`tsvector`, GIN, `ts_rank_cd`) | O Supabase não oferece `pg_search`; o RRF usa só a posição e o reranker reordena, então a falta de IDF pesa pouco. ADR 0004 | sim (só a consulta lexical muda) |
| D04 | Acentos | `unaccent` numa configuração de busca; `translate()` | configuração `portugues_sem_acento` com `unaccent` + `portuguese_stem` | Caminho padrão; o `unaccent` existe no Supabase | sim |
| D05 | Pergunta → consulta lexical | AND (`websearch_to_tsquery`); OR dos termos | OR dos termos, sem stopwords | Com AND, perguntas em linguagem natural quase nunca casam; o ruído do OR é limpo pelo RRF e pelo reranker | sim |
| D06 | O que entra no índice lexical | só o conteúdo; título e seção com peso maior | coluna gerada: título e seção (metadata) com peso A, conteúdo com peso B | "Trocas > Prazo" ajuda a casar "prazo de troca"; coluna gerada não muda a ingestão | sim |
| D07 | Comparar as etapas | estratégia configurável; antes e depois | nenhuma comparação (emenda): muda tudo sem medir | Menos código de produção; perde-se o botão de desligar o reranker | sim |
| D08 | Fornecedor do reranker | Voyage; Cohere; modelo local | Voyage `POST /rerank` | Mesma chave e cliente, sem dependência. ADR 0004 | sim |
| D09 | Modelo do reranker | `rerank-2.5`, `rerank-2.5-lite`, `rerank-3`, `rerank-3-lite` | `rerank-3-lite`, configurável em `conhecimento.rerank.modelo` | Emenda: tem 200 milhões de tokens grátis e funciona sem cartão; o `rerank-2.5` e o `2.5-lite` não têm cota grátis. A Voyage não publica lista de idiomas do `rerank-3`, mas o avalia no domínio multilíngue (51 conjuntos, 31 idiomas, português entre eles) e reporta o `3-lite` 0,8% acima do `2.5-lite` nesse domínio; não há API de idioma: pergunta e trechos vão em português como estão. Não medido neste projeto | sim |
| D10 | Corte de relevância | cosseno ≥ 0,5; nota do reranker | nota do reranker ≥ `corteRelevancia` = 0,5, sem calibração (emenda), ajustável por configuração | O cosseno mede assunto, não resposta; o cross-encoder separa melhor. O cosseno vira só ordenador | sim |
| D11 | ~~Critério do corte~~ | — | cancelada na emenda (o corte não é calibrado) | — | — |
| D12 | Falha do rerank | `FALHA_TECNICA`; cair para a ordem do RRF | `FALHA_TECNICA`, com timeout e retentativa próprios | Sem a nota não há corte calibrado; se a Voyage caiu, o embedding (antes) já falhou | sim |
| D13 | Números do pipeline | — | 20 candidatos de cada lado, `k = 60`, rerank em todos os candidatos, top 4; timeouts de conexão 2 s e leitura 3 s, 1 retentativa | `k = 60` é o do artigo do RRF; pior caso do rerank ~8 s | sim |
| D14 | BM25 | migrar o banco; experimento depois | banco continua no Supabase; experimento numa issue separada, se o humano quiser | Trocar a infraestrutura por um ganho que o reranker provavelmente apaga não compensa sem números | sim |
| D15 | ~~Testes das métricas~~ | — | cancelada na emenda (não há métricas) | — | — |
| D16 | ~~Código da avaliação depois da tabela final~~ | — | cancelada na emenda (o código da avaliação não entra no projeto) | — | — |
| D17 | Regras e testes da busca antiga | manter; substituir | esta spec substitui a RN12 e o CA13; os testes do corte antigo são reescritos (lista em "Impacto") | O corte por cosseno deixa de existir | não (depois do merge, só revertendo) |

## Regras de negócio

### Busca
- RN01: Pergunta nula ou em branco lança `PerguntaInvalidaException` ("Informe a pergunta sobre a loja.") sem chamar a Voyage, o banco nem o reranker (como hoje).
- RN02: Candidatos vetoriais: até `conhecimento.busca.candidatos` (padrão 20) trechos da empresa, do maior para o menor cosseno, **sem corte de similaridade**.
- RN03: Candidatos lexicais: até `conhecimento.busca.candidatos` trechos da empresa que contêm **algum** termo da pergunta, do maior para o menor `ts_rank_cd`; empate pelo id. Termos sem acento e reduzidos ao radical do português, sem stopwords, nos dois lados (trecho e pergunta). Título e seção do trecho pesam mais que o conteúdo. Pergunta só com stopwords não tem candidato lexical e não é erro.
- RN04: Fusão RRF: a pontuação de um trecho é a soma de `1 / (conhecimento.busca.rrf-k + posição)` em cada lista em que aparece (posição começa em 1; padrão `rrf-k` = 60). Trecho presente nas duas listas entra uma vez. Ordem: maior pontuação; no empate, fica antes o que tem a melhor posição na lista vetorial (quem não está nela fica depois).
- RN05: Sem candidatos (a empresa não tem trechos), a busca devolve lista vazia sem chamar o reranker.
- RN06: Todos os candidatos fundidos vão ao reranker com a pergunta e o texto gravado do trecho (que já começa com "título > seção").
- RN07: A busca devolve no máximo `conhecimento.busca.top-k` (padrão 4) trechos com nota **maior ou igual** a `conhecimento.busca.corte-relevancia`, da maior nota para a menor. Nenhum acima do corte: lista vazia (`OK`, e o agente diz que não tem a informação).
- RN08: Cada trecho devolvido traz título, seção e texto, sem id nem nota (o `TrechoEncontrado` não muda).
- RN09: Isolamento: os candidatos vetoriais **e** os lexicais são filtrados pelo `empresaId` do `ToolContext`; nenhum trecho de outra empresa chega ao reranker.

### Reranker
- RN10: `VoyageReranker` chama `POST {conhecimento.embedding.url}/rerank` com `query`, `documents` e `model` (`conhecimento.rerank.modelo`), cabeçalho `Authorization: Bearer` com `conhecimento.embedding.api-key`, sem `top_k`. A resposta é mapeada pelo `index` de cada item para o texto enviado.
- RN11: Timeouts de conexão (`conhecimento.rerank.timeout-conexao`, padrão 2 s) e de leitura (`conhecimento.rerank.timeout-leitura`, padrão 3 s). Até `conhecimento.rerank.retentativas` (padrão 1) retentativas em 429, 5xx e erro de I/O (inclusive timeout), com espera inicial `conhecimento.rerank.espera-inicial` (padrão 200 ms) multiplicada por 3. 4xx que não seja 429 e resposta incoerente não são retentados.
- RN12: Resposta incoerente lança `FalhaRerankException`: quantidade de itens diferente da de textos enviados, `index` repetido ou fora da faixa, nota ausente, ou corpo vazio.
- RN13: Erro HTTP ou de rede vira `FalhaRerankException` com o código HTTP, nunca com a chave nem o corpo da resposta. Ela não implementa `ErroDeNegocio`: a tool classifica como `FALHA_TECNICA` e o turno cai no fallback.

### Configuração
- RN14: Padrões no `ConhecimentoProperties` via `@DefaultValue`: `busca.top-k` 4, `busca.candidatos` 20, `busca.rrf-k` 60, `busca.corte-relevancia` 0,5 (sem calibração; emenda), `rerank.modelo` `rerank-3-lite` (emenda), `rerank.timeout-conexao` 2 s, `rerank.timeout-leitura` 3 s, `rerank.retentativas` 1, `rerank.espera-inicial` 200 ms. `busca.similaridade-minima` deixa de existir. O `application.yaml` não muda.

### Banco
- RN15: A migration liga `unaccent` no schema `extensions`, cria a configuração de busca `portugues_sem_acento` (cópia de `portuguese` com `unaccent` antes de `portuguese_stem`), a coluna `busca_texto tsvector` **gerada e armazenada** em `trecho_documento` (título e seção do metadata com peso A, `content` com peso B) e um índice GIN nela. Trechos já gravados ganham a coluna na própria migration; o cadastro não muda.

### Avaliação (cancelada na emenda de 2026-12-08)
- ~~RA01: Conjunto em `src/test/resources/avaliacao-rag/`: 6 a 8 documentos em Markdown da Loja Demo (trocas, frete, pagamento, cupons, tabela de medidas, horários, garantia) e documentos de uma segunda loja com assuntos parecidos e títulos distintos; ~40 perguntas da Loja Demo, cada uma com categoria (`parafrase`, `termo-exato`, `mista`, `sem-resposta`) e os trechos esperados (título + seção; vazio em `sem-resposta`). As perguntas seguem o estilo da pergunta que o modelo do agente escreve, com algumas coloquiais em `parafrase`. O humano revisa o conjunto antes da primeira execução.~~
- ~~RA02: Execução sob demanda pelo perfil Maven `avaliacao-rag`: classe `*IT` com a tag JUnit `avaliacao-rag`, excluída por padrão no Failsafe, então nunca roda no `./mvnw verify`, no CI nem no PIT (que já ignora `*IT`). Usa Testcontainers + pgvector, o `VoyageEmbeddingModel` e o `VoyageReranker` reais e a `VOYAGE_API_KEY` do `.env`. Nada muda na configuração do JaCoCo, do PIT e do Sonar.~~
- ~~RA03: Métricas por linha da tabela e por categoria: Hit@1, Recall@4 (algum trecho esperado entre os devolvidos), MRR (1/posição do primeiro esperado, 0 se ausente), falso "não sei" (pergunta com resposta e lista vazia), rejeição correta (pergunta `sem-resposta` e lista vazia), vazamento entre lojas, latência p50 e p95 da busca, e tokens estimados da Voyage por pergunta (fórmula de cobrança da Voyage com ~4 caracteres por token; não é o valor cobrado).~~
- ~~RA04: Vazamento entre lojas (algum trecho devolvido pertence a um documento da segunda loja) faz a execução falhar, listando as perguntas. Nenhuma outra métrica reprova a execução.~~
- ~~RA05: Cada execução grava `docs/avaliacao/resultados/AAAA-MM-DD-<rotulo>.md` com a tabela, a configuração usada (modelos, candidatos, `k`, corte) e o detalhe por pergunta (pergunta, categoria, esperados, devolvidos, posição do primeiro esperado).~~
- ~~RA06: Execução "antes" (rótulo `antes`): busca vetorial de hoje, uma linha "vetorial (hoje)". Roda na branch do ticket da avaliação, antes de qualquer mudança na busca.~~
- ~~RA07: Execução "depois" (rótulo `depois`): linha "híbrida + RRF" (4 primeiros de `candidatos`, sem corte, só Hit@1, Recall@4 e MRR; as métricas de "não sei" e rejeição ficam "n/a"); para cada modelo da D09 (`rerank-2.5`, `rerank-2.5-lite`, `rerank-3`, `rerank-3-lite`), a varredura de cortes de 0,05 a 0,95 de 0,05 em 0,05 com os acertos totais de cada corte, o corte escolhido pela D11 e a linha "híbrida + RRF + rerank" com esse corte.~~
- ~~RA08: Comparativo final: `docs/avaliacao/resultados/comparativo.md` junta a linha do "antes", a "híbrida + RRF" e a "híbrida + RRF + rerank" do modelo e corte escolhidos, geral e por categoria. O modelo escolhido é o de maior Recall@4 no corte escolhido; no empate, o mais barato.~~
- ~~RA09: Quem roda a avaliação é o humano (ou o coordenador numa cópia com `.env`): as worktrees dos workers não têm a chave.~~
- ~~RA10: Depois do comparativo, um último ticket remove o runner, o conjunto e o perfil; `docs/avaliacao/plano-avaliacao-rag.md` registra o commit em que o código existiu.~~

## Critérios de aceite (testáveis)
- CA01: Dada uma pergunta nula ou em branco, quando busca, então recebe `PerguntaInvalidaException` e nenhum serviço externo nem o banco é chamado.
- CA02: Dado um trecho que contém um termo exato da pergunta (ex.: `VOLTA15`) e fica fora dos candidatos vetoriais, quando busca, então ele chega ao reranker pelos candidatos lexicais.
- CA03: Dado um trecho com "calça" e "trocas", quando a pergunta tem "calca" ou "trocar", então o trecho é candidato lexical (acento e radical não atrapalham).
- CA04: Dada uma pergunta com vários termos e um trecho que contém só um deles, quando busca, então o trecho é candidato lexical (OR).
- CA05: Dada uma pergunta só com stopwords, quando busca, então não há erro e os candidatos vêm só do lado vetorial.
- CA06: Dados dois trechos com o mesmo termo, um no título ou na seção e outro só no conteúdo, quando busca, então o do título ou seção fica antes na lista lexical.
- CA07: Dado um trecho presente nas duas listas e outro só no topo de uma, quando funde, então a ordem segue a soma do RRF, com o trecho repetido entrando uma vez e o empate resolvido pela posição vetorial.
- CA08: Dada uma empresa sem trechos, quando busca, então recebe lista vazia e o reranker não é chamado.
- CA09: Dados candidatos com notas acima, igual e abaixo do corte, e mais candidatos acima do corte que o top K, quando busca, então recebe no máximo K trechos, todos com nota ≥ corte, da maior para a menor; sem nenhum acima do corte, lista vazia.
- CA10: Dado um trecho com cosseno baixo (abaixo do antigo 0,5) e nota alta no reranker, quando busca, então ele é devolvido (o corte por cosseno não existe mais).
- CA11: Dadas duas empresas com trechos que casam lexicalmente com a mesma pergunta, quando uma busca, então nunca recebe trecho da outra.
- CA12: Dado o `VoyageReranker`, quando reordena, então a requisição leva modelo, pergunta, textos e a chave, e as notas voltam associadas ao texto certo mesmo com a resposta fora de ordem.
- CA13: Dado 429, 5xx ou timeout no rerank, quando reordena, então retenta até o limite e, esgotado, lança `FalhaRerankException`; 401 e resposta incoerente lançam sem retentar; a mensagem nunca traz a chave nem o corpo.
- CA14: Dado o `ConhecimentoProperties` sem o bloco `busca`/`rerank`, quando carrega, então recebe os padrões da RN14.
- CA15: Dada a migration aplicada, quando um documento é cadastrado, então seus trechos têm `busca_texto` preenchida, o `unaccent` está no schema `extensions` e as buscas vetoriais existentes continuam funcionando.
- ~~CA16 (verificação manual): `./mvnw verify` não roda a avaliação; o comando do perfil `avaliacao-rag` roda só ela.~~ (cancelado na emenda)
- ~~CA17 (verificação manual): a execução "antes" gera o arquivo da RA06 na branch do ticket da avaliação, antes do merge de qualquer mudança na busca.~~ (cancelado na emenda)
- ~~CA18 (verificação manual, critério de aceite da feature): na branch do ticket do reranker, antes do merge, a execução "depois" mostra, comparada ao "antes": Recall@4 geral igual ou maior, Recall@4 da categoria `termo-exato` maior, e vazamento zero. Os arquivos da RA07 e da RA08 vão no PR. Se falhar, o PR não segue para o merge até o humano decidir.~~ (cancelado na emenda)
- ~~CA19 (verificação manual): depois do comparativo, o runner, o conjunto e o perfil não existem mais no projeto, e o plano registra o commit em que existiam.~~ (cancelado na emenda)

## Matriz de testes
Seams confirmadas: **S1** `ConhecimentoService.buscar` (unitário com `VectorStore`, `BuscaLexical` e `VoyageReranker` mockados; integração com Testcontainers, `EmbeddingModelFalso` e `VoyageReranker` como `@MockitoBean`) e **S2** `VoyageReranker` (unitário com `MockRestServiceServer`).

| ID | CA/RN | Caminho exercitado | Técnica (partição/limite/decisão/erro/estado) | Entrada → resultado esperado | Nível (unit/integração/e2e) |
|---|---|---|---|---|---|
| BH01 | CA01, RN01 | pergunta nula ou em branco (S1) | partição / erro | `null`, `""`, `"   "` → `PerguntaInvalidaException`; sem interação com `VectorStore`, `BuscaLexical` e `VoyageReranker` (reescreve o T39 da spec do RAG) | unit |
| BH02 | RN02, RN03, RN09 | pedido dos candidatos (S1) | partição | pergunta válida → `similaritySearch` com top K 20, sem corte e filtro `empresaId`; `BuscaLexical` com a empresa, a pergunta e 20 (reescreve "RN12 busca com top-k, corte e filtro da empresa") | unit |
| BH03 | CA07, RN04 | trecho nas duas listas × trecho só no topo de uma (S1) | decisão | vetorial [A, B], lexical [B, C] → ordem enviada ao reranker B, A, C, com B uma vez só | unit |
| BH04 | CA07, RN04 | empate de pontuação RRF (S1) | decisão | vetorial [A], lexical [C] (ambos posição 1) → A antes de C | unit |
| BH05 | RN03, RN04 | lista lexical vazia (S1) | partição | vetorial [A, B], lexical [] → reranker recebe A, B | unit |
| BH06 | CA08, RN05 | sem candidatos (S1) | partição | as duas listas vazias → lista vazia; reranker não é chamado (reescreve "RN12 devolve lista vazia quando nenhum trecho passa do corte") | unit |
| BH07 | CA09, RN07 | nota no limite do corte (S1) | limite | corte 0,5; notas 0,5 e 0,49 → só o de 0,5 | unit |
| BH08 | CA09, RN07 | mais candidatos acima do corte que o top K (S1) | limite | 6 notas acima do corte, fora de ordem → 4 trechos, da maior nota para a menor | unit |
| BH09 | CA09, RN07 | nenhum candidato acima do corte (S1) | partição | todas as notas abaixo → lista vazia, com o reranker chamado | unit |
| BH10 | RN06, RN08 | texto enviado e mapeamento da resposta (S1) | partição | candidato com texto "Política > Frete\n\nEntregamos em 3 dias." e metadata título/seção → reranker recebe a pergunta e esse texto; resposta `TrechoEncontrado("Política", "Frete", texto)` | unit |
| BH11 | RN13, D12 | falha do reranker (S1) | erro | `VoyageReranker` lança `FalhaRerankException` → a busca propaga a mesma exceção | unit |
| BH12 | CA02, RN03 | termo exato só alcançável pelo lado lexical (S1) | decisão | `candidatos` = 1; trecho com `VOLTA15` e cosseno 0,2, outro sem o termo e cosseno 0,9; pergunta com `VOLTA15`; reranker falso dá nota alta a quem tem `VOLTA15` → o trecho de `VOLTA15` é devolvido | integração |
| BH13 | CA03, RN03, RN15 | acento (S1) | partição | trecho "calça" com cosseno baixo, `candidatos` = 1 com outro trecho mais próximo; pergunta "calca" → o trecho de "calça" é candidato | integração |
| BH14 | CA03, RN03, RN15 | radical do português (S1) | partição | trecho com "trocas", pergunta com "trocar", mesmo arranjo do BH13 → candidato | integração |
| BH15 | CA04, RN03 | OR dos termos (S1) | decisão | pergunta "prazo entrega cupom"; trecho só com "cupom", fora dos candidatos vetoriais → candidato | integração |
| BH16 | CA05, RN03 | pergunta só com stopwords (S1) | partição | pergunta "o que é isso" → sem erro; candidatos só vetoriais | integração |
| BH17 | CA06, RN03, RN15 | peso do título e da seção (S1) | decisão | trecho X com o termo na seção, trecho Y com o termo só no conteúdo, trecho Z mais próximo sem o termo; `candidatos` = 1; reranker falso que preserva a ordem recebida → ordem Z, X, e Y fica de fora (com o peso quebrado, viria Y no lugar de X) | integração |
| BH18 | CA11, RN09 | isolamento no lado lexical (S1) | partição | empresa B com trecho que casa lexicalmente com a pergunta, empresa A sem; A busca → nenhum trecho de B devolvido nem enviado ao reranker | integração |
| BH19 | CA10, RN02, RN07 | fim do corte por cosseno (S1) | decisão | trechos com cosseno 0,3 e 0,7; reranker falso dá 0,9 ao de 0,3 e 0,1 ao de 0,7, corte 0,5 → devolve só o de cosseno 0,3 (reescreve os dois T37 do `ConhecimentoServiceIT`) | integração |
| BH20 | CA15, RN15 | migration e coluna gerada (S1) | estado | cadastrar um documento → `busca_texto` não nula nos trechos; `unaccent` no schema `extensions`; configuração `portugues_sem_acento` existe | integração |
| BH21 | CA12, RN10 | requisição e resposta fora de ordem (S2) | partição | 2 textos; resposta com `index` 1 antes do 0 → notas associadas ao texto certo; corpo com `query`, `documents`, `model` configurado, sem `top_k`; cabeçalho `Authorization: Bearer <chave>` | unit |
| BH22 | CA13, RN11 | 429 seguido de sucesso (S2) | decisão | 429 e depois 200 → devolve as notas com 2 requisições | unit |
| BH23 | CA13, RN11 | 5xx em todas as tentativas (S2) | limite | 503 sempre, 1 retentativa → exatamente 2 requisições e `FalhaRerankException` com o código | unit |
| BH24 | CA13, RN11 | timeout de leitura (S2) | erro | 1ª resposta estoura o timeout de leitura, 2ª devolve → notas devolvidas | unit |
| BH25 | CA13, RN13 | 401 (S2) | erro | 401 → `FalhaRerankException` com o código, sem a chave nem o corpo na mensagem, 1 requisição | unit |
| BH26 | CA13, RN12 | resposta incoerente (S2) | erro | parametrizado: menos itens que textos; `index` repetido; `index` fora da faixa; nota ausente; corpo vazio → `FalhaRerankException` sem retentar | unit |
| BH27 | RN11 | timeouts vêm da configuração (S2) | partição | `timeout-conexao` 2 s → cliente HTTP com esse timeout de conexão; leitura configurada na fábrica | unit |
| BH28 | CA14, RN14 | padrões da configuração | partição | só a chave informada → padrões da RN14; um valor sobrescrito vale e os outros ficam no padrão (reescreve os asserts de `similaridadeMinima` do `ConhecimentoPropertiesTest`) | unit |

## Casos de borda e erros
- Pergunta nula, vazia ou só espaços: `PerguntaInvalidaException` (BH01).
- Pergunta só com stopwords: consulta lexical vazia, sem erro (BH16).
- Pergunta com caracteres especiais de `tsquery` (`&`, `|`, `!`, `:`, aspas): a pergunta passa pelo parser de texto do Postgres (não é colada como `tsquery`), então não quebra a consulta. Coberto pelo mesmo caminho do BH15; nenhum teste extra.
- Empresa sem trechos: lista vazia sem rerank (BH06).
- Candidatos abaixo de 20 de cada lado: vai o que houver.
- Nota exatamente no corte: entra (BH07).
- Voyage fora do ar: o embedding da pergunta falha antes (`FalhaEmbeddingException`, já coberta pela spec do RAG); o rerank falha com `FalhaRerankException` (BH11, BH23 a BH26).
- Rerank pendurado: até ~8 s no pior caso (2 × 3 s de leitura + 2 s de conexão + espera), depois `FALHA_TECNICA`.
- Concorrência: a busca só lê; o cadastro e o apagar não mudam.
- Isolamento: filtro `empresaId` nos dois lados (BH18; o T36 da spec do RAG continua cobrindo o lado vetorial).

## Impacto
- **Banco:** migration nova (versão reservada nos tickets) com `CREATE EXTENSION unaccent` no schema `extensions`, a configuração `portugues_sem_acento`, a coluna gerada `busca_texto` e o índice GIN. Os trechos já existentes no Supabase ganham a coluna na própria migration (a tabela é reescrita; volume pequeno). RLS já está ligado em `trecho_documento`. O `PgVectorStore` continua gravando só `id`, `content`, `metadata` e `embedding`.
- **APIs públicas:** `ConhecimentoService.buscar` mantém a assinatura e o retorno; muda o comportamento (RN02 a RN07). Nova exceção pública `FalhaRerankException`. A tool, o prompt e a página não mudam.
- **Testes existentes reescritos (D17, aval do humano no grill):** no `ConhecimentoServiceTest`, "T39 recusa pergunta nula ou em branco" (BH01), "RN12 busca com top-k, corte e filtro da empresa" (BH02) e "RN12 devolve lista vazia quando nenhum trecho passa do corte" (BH06); no `ConhecimentoServiceIT`, os dois T37 (BH19); no `ConhecimentoPropertiesTest`, os asserts de `similaridadeMinima` (BH28); o `ConhecimentoTeste.propriedades()` passa a montar a `Busca` nova. O T36, os T34 e o T38 não mudam.
- **Configuração:** `ConhecimentoProperties` muda (RN14); `application.yaml` e `pom.xml` não mudam.
- **Segurança:** a chave da Voyage continua só no `.env`; logs e exceções sem a chave nem o corpo. O texto dos trechos candidatos vai à Voyage no rerank, como já vai no embedding (documentos públicos da loja).
- **Desempenho e custo:** uma chamada a mais à Voyage por consulta (rerank de até 40 trechos de até ~500 tokens: até ~20 mil tokens no pior caso). `rerank-3-lite` (padrão): 200 milhões de tokens grátis por conta, depois US$ 0,02 por milhão; `rerank-3`: 200 milhões grátis, depois US$ 0,05; `rerank-2.5` e `rerank-2.5-lite` não têm cota grátis (US$ 0,05 e US$ 0,02 por milhão desde o primeiro token). Sem forma de pagamento cadastrada, a Voyage aplica um limite baixo de requisições por minuto, e cada consulta passa a fazer duas chamadas (embedding e rerank). A consulta lexical usa o índice GIN e é desprezível no volume de uma loja.
- **Documentação:** `docs/arquitetura/rag.md` (fluxo de consulta), os diagramas `rag-consulta` e o CLAUDE.md (seção `conhecimento/`) são atualizados no PR da busca híbrida. ADR 0004 registra a escolha da busca híbrida e vai no mesmo PR. O glossário não muda.

## Perguntas em aberto
