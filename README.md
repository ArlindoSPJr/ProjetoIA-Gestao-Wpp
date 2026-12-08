# Gestão IA WhatsApp

Agente de atendimento para lojas no WhatsApp, em Java 21 e Spring Boot 4 com Spring AI. O agente consulta produtos e estoque, monta o carrinho e responde dúvidas sobre a loja a partir de uma base de conhecimento (RAG). Um sistema de gestão, que funciona sem a IA, é a fonte da verdade.

Projeto de estudos e portfólio. O contexto do produto e as decisões estão em [`docs/contexto.md`](docs/contexto.md).

## Arquitetura do RAG

A base de conhecimento é uma **tool** do agente (`consultar_base_conhecimento`): o Claude decide quando chamá-la, a Voyage AI gera os embeddings e o pgvector no Supabase guarda os trechos, sempre filtrados pela empresa. Detalhes em [`docs/arquitetura/rag.md`](docs/arquitetura/rag.md).

### Visão geral

![Visão geral do RAG](docs/arquitetura/img/rag-visao-geral.png)

### Pipeline de ingestão

A preparação transforma o arquivo ou o texto em Markdown sem gravar nada. O cadastro divide o texto revisado pelo dono da loja em trechos e grava o documento e os trechos com embedding numa transação só.

![Pipeline de ingestão do RAG](docs/arquitetura/img/rag-ingestao.png)

### Pipeline da consulta

O Claude escreve a pergunta já considerando o histórico e chama a tool. A empresa vem do `ToolContext`, nunca do modelo. A busca é híbrida, sempre filtrada por empresa: 20 candidatos por cosseno e 20 por full-text, fundidos por RRF e reranqueados pela Voyage; voltam até 4 trechos com nota ≥ 0,5. Uma falha técnica leva o turno ao fallback.

![Pipeline da consulta do RAG](docs/arquitetura/img/rag-consulta.png)

## Stack

- Java 21, Spring Boot 4.2, Spring Modulith (monolito modular)
- Spring AI 2.1 com Claude (Anthropic) e embeddings da Voyage AI
- PostgreSQL (Supabase) com pgvector, Spring Data JPA e Flyway
- Testes com JUnit, Testcontainers, JaCoCo e PIT

## Como rodar

Copie `.env.example` para `.env` e preencha as credenciais do banco, `ANTHROPIC_API_KEY` e `VOYAGE_API_KEY`.

```bash
./mvnw spring-boot:run   # depois abra http://localhost:8080
./mvnw test              # testes unitários
./mvnw clean verify      # unitários + integração (precisa do Docker)
```
