# Plano de avaliação da busca da base de conhecimento

Status: aprovado com a spec em 2026-12-08 (acompanha a spec `docs/specs/2026-12-08-busca-hibrida-rerank.md`, regras RA01 a RA10). O comando exato e o conjunto de perguntas vieram com o ticket da avaliação (#53).

## Objetivo

Medir a qualidade da **recuperação** (quais trechos a busca devolve para cada pergunta) antes e depois da troca da busca vetorial pela busca híbrida com RRF e reranker, com os mesmos dados. Não mede o texto final do agente (isso é a issue #19).

## Pré-requisitos

| Item | Por quê |
|---|---|
| Docker rodando | A avaliação sobe um Postgres com pgvector pelo Testcontainers (`pgvector/pgvector:pg17`), com as mesmas migrations do Supabase. |
| `VOYAGE_API_KEY` no `.env` da raiz | Embedding e rerank reais. Os testes normais nunca chamam a Voyage; a avaliação é a exceção, por isso roda fora do `verify` e do CI. |
| Cota da Voyage | Cada execução usa poucos milhões de tokens no pior caso (cadastro dos documentos + ~40 perguntas × até 4 modelos de rerank), dentro dos 200 milhões grátis de cada modelo. |
| Branch certa | "Antes": branch do ticket da avaliação, antes de qualquer mudança na busca. "Depois": branch do ticket do reranker, antes do merge. |
| Quem roda | O humano (ou o coordenador numa cópia com `.env`). As worktrees dos workers não têm a chave. |

## Como rodar

```bash
./mvnw test-compile failsafe:integration-test failsafe:verify -Pavaliacao-rag
```

No PowerShell, `.\mvnw.cmd test-compile failsafe:integration-test failsafe:verify -Pavaliacao-rag`.

A classe da avaliação (`AvaliacaoRagIT`) termina em `IT` e tem a tag JUnit `avaliacao-rag`, que o Failsafe exclui por padrão: o `./mvnw verify`, o CI e o PIT nunca a executam. O perfil `avaliacao-rag` troca a exclusão por `groups=avaliacao-rag`, então o comando acima roda só essa classe. Nada muda na configuração do JaCoCo, do PIT e do Sonar.

Por que não é `./mvnw verify -Pavaliacao-rag`: o `verify` também roda o `jacoco:check`, que reprovaria a cobertura de um único teste. Por isso o comando chama os goals do Failsafe direto. `failsafe:integration-test` sozinho não reprova o build quando o teste falha; é o `failsafe:verify` que lê o resultado e termina o build com `BUILD FAILURE`.

Antes de rodar:

- Docker rodando e `VOYAGE_API_KEY` no `.env` da raiz (ver "Pré-requisitos"). Sem o Docker, o Testcontainers falha ao subir o Postgres. Sem a chave, a avaliação falha logo no começo, antes de chamar a Voyage, com a mensagem `VOYAGE_API_KEY ausente: defina no .env da raiz; a avaliação usa a Voyage real`.
- O runner usa a política de retentativa de produção do embedding (2 retentativas, 200 ms) e faz uma pausa de 1 s entre as chamadas, fora da medição de latência. Se a Voyage devolver 429 (limite de requisições por minuto da conta), a execução falha com `FalhaEmbeddingException`; rode de novo acrescentando `-Dconhecimento.embedding.retentativas=5 -Dconhecimento.embedding.espera-inicial=2s`. A seção "Configuração" do resultado registra as retentativas usadas e avisa que a latência inclui as esperas; só compare p50 e p95 entre execuções com a mesma configuração.
- O resultado vai para `docs/avaliacao/resultados/AAAA-MM-DD-antes.md` (a data é a do dia da execução). Quem roda é o humano (ou o coordenador); o arquivo gerado entra no PR da avaliação.

Formato dos arquivos de documento do conjunto (`src/test/resources/avaliacao-rag/loja-demo/` e `outra-loja/`): um Markdown por documento. A primeira linha é `# Título`, que vira o título do documento e **não** faz parte do texto cadastrado; as seções começam com `## `, e o `DivisorDeTrechos` divide o texto por essas seções, e os "esperados" das perguntas citam título + seção. As perguntas ficam em `perguntas.json`, no mesmo diretório.

## Conjunto de dados

Fica em `src/test/resources/avaliacao-rag/` e é revisado pelo humano antes da primeira execução. Os mesmos dados valem para o "antes" e o "depois".

- **Documentos da Loja Demo** (6 a 8, em Markdown com títulos): trocas e devoluções, frete e prazos, formas de pagamento, cupons, tabela de medidas, horários e contato, garantia.
- **Documentos de uma segunda loja**, com assuntos parecidos e títulos distintos, só para detectar vazamento.
- **~40 perguntas da Loja Demo**, cada uma com categoria e trechos esperados (título + seção):

| Categoria | O que testa | Exemplo |
|---|---|---|
| `parafrase` | Palavras diferentes das do documento (inclui algumas coloquiais) | "Da pra trocar se ficou apertado?" |
| `termo-exato` | Cupom, sigla, número, tamanho | "O cupom VOLTA15 vale para frete?" |
| `mista` | Termo exato dentro de uma pergunta descritiva | "Qual o prazo para trocar uma calça tamanho 42?" |
| `sem-resposta` | Assunto que a base não cobre (o esperado é lista vazia) | "Vocês vendem bicicleta?" |

As perguntas seguem o estilo da pergunta que o modelo do agente passa à tool (frase completa e clara), porque é ela que a busca recebe, não a mensagem crua do cliente.

## Métricas

| Métrica | Definição |
|---|---|
| Hit@1 | % das perguntas com resposta em que o 1º trecho devolvido é um esperado |
| Recall@4 | % das perguntas com resposta em que algum esperado está entre os devolvidos |
| MRR | Média de 1/posição do primeiro esperado (0 se ausente) |
| Falso "não sei" | % das perguntas com resposta que voltaram com lista vazia |
| Rejeição correta | % das perguntas `sem-resposta` que voltaram com lista vazia |
| Vazamento entre lojas | Nº de perguntas que devolveram trecho da segunda loja. Precisa ser 0: qualquer vazamento faz a execução falhar |
| Latência p50 / p95 | Tempo da busca por pergunta (embedding + banco + rerank) |
| Tokens estimados | Estimativa por pergunta pela fórmula de cobrança da Voyage, com ~4 caracteres por token (não é o valor cobrado) |

Todas aparecem no geral e por categoria. As métricas não têm teste automatizado; cada arquivo de resultado traz o detalhe por pergunta (pergunta, categoria, esperados, devolvidos, posição do primeiro esperado) para conferir qualquer número à mão.

## Execuções

| Execução | Quando | Linhas da tabela |
|---|---|---|
| `antes` | Ticket da avaliação, antes de mudar a busca | vetorial (hoje): top 4, cosseno ≥ 0,5 |
| `depois` | Ticket do reranker, antes do merge | híbrida + RRF (4 primeiros, sem corte; "não sei" e rejeição = n/a) · para cada modelo (`rerank-2.5`, `rerank-2.5-lite`, `rerank-3`, `rerank-3-lite`): varredura de cortes de 0,05 a 0,95 e a linha "híbrida + RRF + rerank" no corte escolhido |

**Corte escolhido:** o que maximiza os acertos totais (perguntas com resposta com um esperado entre os devolvidos + perguntas `sem-resposta` com lista vazia); no empate, o menor corte.
**Modelo escolhido:** o de maior Recall@4 no corte escolhido; no empate, o mais barato. Modelo e corte viram os padrões do `ConhecimentoProperties` no mesmo PR.

## Critério de aceite da feature

Na execução `depois`, comparada à `antes`:

1. Recall@4 geral igual ou maior;
2. Recall@4 da categoria `termo-exato` maior;
3. vazamento zero.

Se algum falhar, o PR do reranker não segue para o merge até o humano decidir (ajustar candidatos, corte ou modelo).

## Resultados

- `docs/avaliacao/resultados/AAAA-MM-DD-antes.md`
- `docs/avaliacao/resultados/AAAA-MM-DD-depois.md`
- `docs/avaliacao/resultados/comparativo.md`: a tabela final, com o formato abaixo.

| Busca | Hit@1 | Recall@4 | MRR | Falso "não sei" | Rejeição correta | Vazamento | p50 | p95 | Tokens/pergunta |
|---|---|---|---|---|---|---|---|---|---|
| Vetorial (hoje) | | | | | | | | | |
| Híbrida + RRF | | | | n/a | n/a | | | | |
| Híbrida + RRF + rerank (`<modelo>`, corte `<x>`) | | | | | | | | | |

Mais a mesma tabela por categoria.

## Depois da tabela final

Um último ticket remove o runner, o conjunto de dados e o perfil `avaliacao-rag`. Ficam este plano e os resultados. Commit em que o código da avaliação existiu: `<preenchido no ticket de remoção>`.
