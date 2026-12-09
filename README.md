# Gestão IA WhatsApp

Agente de atendimento para lojas no WhatsApp, em Java 21 e Spring Boot 4 com Spring AI. O agente consulta produtos e estoque, monta o carrinho e responde dúvidas sobre a loja a partir de uma base de conhecimento (RAG). Um sistema de gestão, que funciona sem a IA, é a fonte da verdade.

Projeto de estudos e portfólio. O contexto do produto e as decisões estão em [`docs/contexto.md`](docs/contexto.md).

## Arquitetura do RAG

A base de conhecimento é uma **tool** do agente (`consultar_base_conhecimento`): o Claude decide quando chamá-la, a Voyage AI gera os embeddings e o pgvector no Supabase guarda os trechos, sempre filtrados pela empresa. Detalhes em [`docs/arquitetura/rag.md`](docs/arquitetura/rag.md).

### Visão geral

![Visão geral do RAG](docs/arquitetura/img/rag-visao-geral.png)

### Pipeline de ingestão

O texto revisado pelo dono da loja vira um trecho por seção, a Voyage gera o vetor de cada trecho e o documento é gravado com os trechos numa transação só.

![Pipeline de ingestão do RAG](docs/arquitetura/img/rag-ingestao.png)

### Pipeline da consulta

O Claude decide se precisa da base de conhecimento e, se precisar, chama a tool com a pergunta já reescrita a partir do histórico.

![Pipeline da consulta do RAG](docs/arquitetura/img/rag-consulta.png)

### Busca híbrida

A busca vetorial (significado) e a full-text (palavras) rodam em paralelo, sempre filtradas pela empresa. Os 20 melhores de cada uma são fundidos por RRF, a Voyage reordena por relevância e voltam até 4 trechos com nota ≥ 0,5.

![Busca híbrida do RAG](docs/arquitetura/img/rag-busca-hibrida.png)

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
