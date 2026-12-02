# Arquitetura do RAG (base de conhecimento da loja)

Status: decidida no grill de 2026-11-30. A fonte de verdade das regras é a spec `docs/specs/2026-11-30-rag-base-conhecimento.md`; este documento só descreve a forma do sistema.

Termos de domínio no `GLOSSARY.md` (Documento da loja, Base de conhecimento, Trecho, Extração, Estruturação, Dono da loja). Decisões caras de desfazer nos ADRs 0002 (embedding pela Voyage) e 0003 (módulo `conhecimento` usa o Spring AI).

## Visão geral

O RAG é uma **tool** do agente (`consultar_base_conhecimento`), no mesmo `ToolRegistry` das tools de produto e carrinho. O modelo do agente decide quando chamá-la; não há roteador separado nem advisor de RAG. A base guarda só texto revisado pelo dono da loja, dividido em trechos com embedding da Voyage, no pgvector do Supabase.

## Entrada do cliente e as tools

```mermaid
flowchart LR
    C[Cliente<br/>WhatsApp ou página da demo] -->|POST /api/simulador/mensagens| SC[SimuladorController]
    SC -->|processarMensagem| AS[AtendimentoService]
    AS --> NW[NumeroWhatsappService<br/>número → empresaId]
    AS --> CS[ClienteService<br/>user_id → clienteId]
    AS -->|responder empresaId, clienteId, texto| AG

    subgraph AG[AgenteSpringAi: lock por cliente, snapshot da memória]
        LI[LimiteIteracoesAdvisor<br/>loop de tools, até 5 chamadas] --> MM[MessageChatMemoryAdvisor<br/>histórico do cliente]
        MM --> SL[SimpleLoggerAdvisor]
    end

    SL -->|prompt + histórico + tools| M[Modelo do agente<br/>Claude Haiku, agente.modelo]
    M -.->|texto final ou tool_use| LI
    LI -->|executa, via ToolCallbackMonitorado| T

    subgraph T[Tools: empresaId e clienteId do ToolContext]
        P1[consultar_produto] --> PS[ProdutoService]
        P2[consultar_estoque] --> PS
        K1[adicionar_ao_carrinho] --> KS[CarrinhoService]
        K2[remover_do_carrinho] --> KS
        K3[ver_carrinho] --> KS
        R[consultar_base_conhecimento<br/>NOVA] --> CO[ConhecimentoService<br/>NOVO]
    end

    CO -->|embedding da pergunta| V[Voyage]
    CO -->|busca por similaridade| PG[(pgvector)]
```

- O modelo pode pedir várias tools na mesma resposta. Uma mensagem como "tem camisas M? Qual o horário?" gera `consultar_produto` e `consultar_base_conhecimento` na mesma iteração.
- O argumento `pergunta` é escrito pelo modelo do agente, que já vê o histórico. Por isso não há passo separado de reescrita da pergunta (history-aware retrieval).
- Desfechos da tool, pela classificação do `ToolCallbackMonitorado`:

| Situação | Status | O cliente recebe |
|---|---|---|
| Trechos acima do corte | `OK` | Resposta baseada nos trechos |
| Nenhum trecho acima do corte | `OK`, lista vazia | "Não tenho essa informação, um atendente pode ajudar" |
| Voyage ou pgvector fora do ar | `FALHA_TECNICA` | Fallback do turno inteiro, memória restaurada |

## Ingestão

```mermaid
flowchart LR
    D[Dono da loja] -->|arquivo PDF/PNG/JPEG ou texto| EX[POST /api/simulador/conhecimento/extracoes]
    EX --> ME[Modelo de extração<br/>Haiku, conhecimento.extracao.modelo]
    ME -->|arquivo| MD[Markdown transcrito]
    ME -->|texto| VE{Verificação sem IA<br/>parágrafos idênticos?}
    VE -- sim --> MD
    VE -- não, 2ª falha --> OR[Texto original + aviso]
    MD -.->|para revisar, nada gravado| D
    OR -.-> D
    D -->|título + texto revisado + origem| DO[POST /api/simulador/conhecimento/documentos]
    DO --> DV[Divide em trechos]
    DV --> VO[Voyage<br/>input_type=document]
    VO --> TX[Uma transação:<br/>documento + trechos]
    TX --> PG[(pgvector)]
```

- **Preparação separada do cadastro.** `/extracoes` não grava nada. PDF e imagem são transcritos em Markdown; texto colado ganha só títulos, e a verificação confere que os parágrafos, sem as linhas `#`, são idênticos ao original e na mesma ordem. Só o texto revisado pelo dono chega ao `/documentos`. O arquivo original não é guardado.
- **Cadastro síncrono e atômico.** Se a Voyage falhar, nada é gravado e o dono recebe o erro.
- **Também:** listar e apagar documentos (apagar remove os trechos). Editar é apagar e enviar de novo. O `/reset` da demo não mexe na base.
- **Empresa:** na demo vem do número do simulador. O `ConhecimentoService` recebe `empresaId`, pronto para uma rota autenticada no futuro painel.

### Divisão em trechos

1. Quebra o Markdown nos títulos (`#`, `##`, `###`); cada seção guarda o caminho ("Trocas e devoluções > Prazo").
2. Cada seção vira um trecho, por menor que seja.
3. Seção acima de `conhecimento.trecho.max-caracteres` (2000) é subdividida entre parágrafos, nunca no meio de um, sem sobreposição. Tabela Markdown nunca é cortada.
4. Texto sem títulos vira uma seção com o título do documento.
5. O texto enviado ao embedding leva o contexto na frente: `"<título do documento> > <seção>: <conteúdo>"`.
6. Metadado de cada trecho: `empresaId`, `documentoId`, título do documento, caminho da seção, ordem.

## Consulta

```mermaid
flowchart LR
    M[Modelo do agente] -->|tool_use consultar_base_conhecimento pergunta| T[Tool]
    T -->|empresaId do ToolContext| CS[ConhecimentoService.buscar]
    CS --> VO[Voyage<br/>input_type=query]
    VO --> BU[Busca por cosseno<br/>filtro empresaId<br/>top 4 acima do corte]
    BU --> PG[(pgvector)]
    BU -.->|até 4 trechos: título, seção, texto<br/>lista vazia se nada passar do corte| M
```

- Top K e corte de similaridade têm o padrão no `ConhecimentoProperties`; o bloco `conhecimento:` do `application.yaml` só sobrescreve o que muda por ambiente.
- A resposta não traz ids nem pontuação.
- O prompt de sistema inclui dúvidas sobre a loja no escopo, manda consultar a base antes de responder e dizer quando não sabe, e reafirma que preço e estoque só vêm das tools de produto, mesmo que um documento cite valores.

## Componentes novos

### `VoyageEmbeddingModel`

Implementa o `EmbeddingModel` do Spring AI sobre a API HTTP da Voyage (`voyage-4-lite`, 1024 dimensões) com `RestClient`. A chave `VOYAGE_API_KEY` vem do `.env`.

- Traduz requisição e resposta, ordenando os vetores pelo `index` da resposta.
- Usa `input_type` `document` na ingestão e `query` na busca.
- Informa a dimensão pela configuração, sem chamar a API.
- Confere um vetor por texto e 1024 números em cada.
- Divide em lotes conforme os limites da Voyage.
- Até 2 retentativas em 429, 5xx e timeout, com espera crescente configurável; 400 e 401 não retentam.
- Erros viram exceção técnica, nunca `ErroDeNegocio`.

Não divide texto, não grava e não filtra por empresa.

### pgvector no Supabase

- A extensão `vector` é ligada pela migration (versão reservada nos tickets) no schema `extensions`, criado se faltar, para o Supabase e o Testcontainers ficarem iguais.
- A tabela de trechos é criada pelo Flyway (`initialize-schema` desligado): `vector(1024)`, índice HNSW por cosseno, RLS ligado na mesma migration.
- `search_path` com `public, extensions` pelo `spring.datasource.hikari.connection-init-sql`.
- O `PgVectorStore` usa o `JdbcTemplate` da mesma DataSource do JPA.
- Testes de integração usam a imagem `pgvector/pgvector:pg17`.

## Módulos

`conhecimento` é um módulo do lado da IA, autorizado a usar o Spring AI (ADR 0003). A regra "gestão sem IA" continua valendo para `empresa`, `cliente`, `produto` e `carrinho`.

| Módulo | `allowedDependencies` | Usa Spring AI |
|---|---|---|
| `comum` | nenhum | não |
| `empresa`, `cliente` | nenhum | não |
| `produto` | `comum` | não |
| `carrinho` | `produto`, `comum` | não |
| `conhecimento` (novo) | `comum` | sim: `VectorStore`, `VoyageEmbeddingModel`, Claude na extração |
| `ai` | `produto`, `carrinho`, `comum`, `conhecimento` | sim |
| `atendimento` | `empresa`, `cliente`, `ai` | não |
| `simulador` | todos os outros | não |
