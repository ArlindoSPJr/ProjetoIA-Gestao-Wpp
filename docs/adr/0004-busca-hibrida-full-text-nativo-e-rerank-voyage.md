# Busca híbrida com full-text nativo do Postgres, RRF e rerank da Voyage

A busca da base de conhecimento passou de só vetorial para híbrida: candidatos vetoriais (pgvector) e lexicais (full-text nativo do Postgres, com `unaccent` e radical do português) fundidos por Reciprocal Rank Fusion e reordenados pelo reranker da Voyage, com o corte de relevância na nota do reranker em vez do cosseno. O banco continua no Supabase. Spec: `docs/specs/2026-12-08-busca-hibrida-rerank.md`.

## Considered Options

- **BM25 de verdade (`pg_search` da ParadeDB, `pg_textsearch` da Timescale):** pontuação com IDF, melhor para termos raros. O Supabase não oferece nenhuma das duas (a lista de extensões de `supabase/postgres` não as inclui), e usá-las exigiria sair do Supabase e operar o próprio Postgres. Como o RRF só usa a posição de cada trecho e o reranker reordena tudo, a falta de IDF pesa pouco. Um experimento medindo a diferença fica para uma issue separada.
- **Consulta lexical com AND (`websearch_to_tsquery`, como no guia de busca híbrida do Supabase):** perguntas em linguagem natural quase nunca casam com todos os termos. Usamos OR dos termos.
- **Reranker da Cohere:** conta e chave novas. **Modelo local (bge-reranker):** dependência pesada (ONNX/DJL) e CPU da aplicação. A Voyage já é o provedor de embedding (ADR 0002): mesma chave, mesmo `RestClient`, nenhuma dependência nova.
- **Manter o corte por cosseno:** o cosseno mede proximidade de assunto e não é calibrado; a nota do cross-encoder separa melhor "responde" de "fala do mesmo assunto".

## Consequences

- Cada consulta faz duas chamadas à Voyage (embedding da pergunta e rerank). Se a Voyage cair, a consulta falha como falha técnica; não há degradação para a ordem do RRF, porque sem a nota não há corte calibrado.
- O corte (0,5) e o modelo do reranker (`rerank-3-lite`) não foram calibrados neste projeto: a avaliação com a Voyage real foi cancelada na emenda de 2026-12-08. Ambos são ajustáveis (`conhecimento.busca.corte-relevancia`, `conhecimento.rerank.modelo`), e mudar de modelo pede conferir o corte.
- Trocar o motor lexical (ex.: para BM25) muda só a consulta lexical: a fusão usa a posição, não a nota.
- Qualquer busca nova sobre `trecho_documento` precisa repetir o filtro `empresaId` nos dois lados.
