# Base de conhecimento da loja (RAG)
Status: aprovada (2026-11-30); emendas aprovadas em 2026-12-01 (RN06: texto só com títulos; T59 · Impacto/Configuração: padrões no `ConhecimentoProperties`, YAML só com o que muda por ambiente)

## Problema e objetivo
Hoje o agente só responde sobre produtos, estoque, preço e carrinho. Perguntas como "posso trocar?", "qual o comprimento da M?" ou "qual o horário?" ficam sem resposta, porque essas regras só existem na cabeça do dono da loja ou em PDFs e imagens soltos. Esta feature deixa o dono da loja cadastrar documentos da loja (texto, PDF ou imagem), que viram uma base de conhecimento por empresa, e dá ao agente a tool `consultar_base_conhecimento` para buscar trechos dela quando a pergunta for sobre a loja. Preço e estoque continuam vindo só do catálogo.

Arquitetura resumida em `docs/arquitetura/rag.md`. Termos no `GLOSSARY.md` (Dono da loja, Documento da loja, Base de conhecimento, Trecho, Extração, Estruturação). ADRs: 0002 (embedding pela Voyage) e 0003 (módulo `conhecimento` usa o Spring AI).

## Fora do escopo
- Login, painel do dono e rota de cadastro por empresa autenticada: na demo, a empresa vem do número do simulador.
- DOCX e outros formatos além de texto, PDF, PNG e JPEG.
- Editar documento no lugar (editar = apagar e cadastrar de novo), versões de documento.
- Guardar o arquivo original enviado.
- RAG multimodal (guardar e devolver imagens): imagem vira texto na extração.
- Ingestão assíncrona, status de indexação, reindexação em massa.
- Passo de reescrita da pergunta (history-aware) e instrução de pergunta autocontida na tool: vão para o roteiro de verificação manual (ver "Impacto") e só entram se ele mostrar necessidade.
- Seed de documentos e limpeza da base no `/reset` da demo.
- Handoff real para atendente quando a base não tem a resposta.
- Avaliação automática (evals) da qualidade das respostas.

## Fluxos

### Preparação (extração ou estruturação), sem gravar nada
```mermaid
flowchart TD
    A[Dono envia arquivo ou texto<br/>POST /api/simulador/conhecimento/extracoes] --> B{Arquivo ou texto?}
    B -- arquivo --> C{Vazio?}
    C -- sim --> E400a[400: arquivo vazio]
    C -- não --> D{Maior que 10 MB?}
    D -- sim --> E413[413: arquivo grande demais]
    D -- não --> F{Tipo pelo conteúdo:<br/>PDF, PNG ou JPEG?}
    F -- não --> E415[415: tipo não suportado]
    F -- sim --> G[Modelo de extração transcreve em Markdown]
    G --> H{Desfecho}
    H -- parou por max_tokens<br/>ou a API recusou o arquivo --> E422[422: não foi possível ler o documento]
    H -- falha técnica --> E503[503: serviço indisponível, tente de novo]
    H -- ok --> OK1[200: Markdown para revisar]
    B -- texto --> I{Vazio ou acima de 20 mil caracteres?}
    I -- sim --> E400b[400: texto inválido]
    I -- não --> J{Já tem título Markdown?}
    J -- sim --> OK2[200: texto como veio, sem chamar o modelo]
    J -- não --> K[Modelo estrutura: só insere títulos]
    K -- falha técnica --> E503
    K --> L{Verificação: parágrafos idênticos<br/>e na mesma ordem?}
    L -- sim --> OK3[200: texto com títulos]
    L -- não, 1ª vez --> K
    L -- não, 2ª vez --> OK4[200: texto original + aviso]
```

### Cadastro de documento
```mermaid
flowchart TD
    A[Dono envia título, texto revisado e origem<br/>POST /api/simulador/conhecimento/documentos] --> B{Título, texto e origem válidos?}
    B -- não --> E400[400: documento inválido]
    B -- sim --> C[Divide em trechos por seção]
    C --> D[Transação: grava o documento]
    D --> E[Embedding dos trechos na Voyage<br/>input_type=document]
    E -- 429, 5xx ou timeout --> R{Restam retentativas?}
    R -- sim --> E
    R -- não --> X[Rollback: nada gravado<br/>503: serviço indisponível]
    E -- outro erro HTTP ou resposta incoerente --> X
    E -- ok --> F[Grava os trechos no pgvector]
    F --> G[Commit · 201 com o documento]
```

### Consulta pela tool, dentro do turno
```mermaid
flowchart TD
    A[Modelo pede consultar_base_conhecimento pergunta] --> B{Pergunta em branco?}
    B -- sim --> EN[ERRO_NEGOCIO: modelo recebe a mensagem e o turno segue]
    B -- não --> C[Embedding da pergunta na Voyage<br/>input_type=query, com retentativas]
    C -- falha --> FT[FALHA_TECNICA: fallback do turno, memória restaurada]
    C -- ok --> D[Busca por cosseno no pgvector<br/>filtro empresaId do ToolContext<br/>top K, similaridade mínima]
    D -- falha do banco --> FT
    D --> E{Algum trecho acima do corte?}
    E -- não --> V[OK: lista vazia + mensagem<br/>bot diz que não tem a informação]
    E -- sim --> T[OK: até K trechos com título, seção e texto]
```

### Listar e apagar
```mermaid
flowchart TD
    A[GET /documentos] --> B[200: documentos da empresa, mais recentes primeiro]
    C[DELETE /documentos/id] --> D{Documento existe e é da empresa?}
    D -- não --> E404[404: documento não encontrado]
    D -- sim --> F[Transação: apaga os trechos e o documento] --> G[204]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    namespace conhecimento {
        class ConhecimentoService {
            +prepararArquivo(ArquivoEnviado) TextoPreparado
            +prepararTexto(String) TextoPreparado
            +cadastrar(UUID empresaId, NovoDocumento) DocumentoResumo
            +listar(UUID empresaId) List~DocumentoResumo~
            +apagar(UUID empresaId, UUID documentoId)
            +buscar(UUID empresaId, String pergunta) List~TrechoEncontrado~
        }
        class ExtratorDeTexto {
            ~transcrever(bytes, TipoArquivo) String
            ~estruturar(String) String
        }
        class VerificadorDeEstruturacao {
            ~preservaOTexto(String original, String estruturado) boolean
        }
        class DivisorDeTrechos {
            ~dividir(String titulo, String texto) List~TrechoDividido~
        }
        class VoyageEmbeddingModel {
            +call(EmbeddingRequest) EmbeddingResponse
            +embed(String) float[]
            +embed(Document) float[]
            +dimensions() int
        }
        class TipoArquivo {
            <<enum>>
            PDF
            PNG
            JPEG
            ~detectar(bytes) Optional~TipoArquivo~
        }
        class DocumentoLoja {
            <<entity>>
        }
        class DocumentoLojaRepository {
            <<interface>>
        }
        class ConhecimentoProperties {
            <<record>>
        }
    }
    namespace ai_tools {
        class ConhecimentoTool {
            +consultarBaseConhecimento(String pergunta, ToolContext) ConsultarBaseConhecimentoResponse
        }
    }
    namespace simulador {
        class SimuladorController {
            +prepararArquivo(MultipartFile) TextoPreparado
            +prepararTexto(PrepararTextoRequest) TextoPreparado
            +cadastrar(NovoDocumento) DocumentoResumo
            +listar() List~DocumentoResumo~
            +apagar(UUID)
        }
    }
    ConhecimentoService --> ExtratorDeTexto
    ConhecimentoService --> VerificadorDeEstruturacao
    ConhecimentoService --> DivisorDeTrechos
    ConhecimentoService --> DocumentoLojaRepository
    ConhecimentoService --> VectorStore
    VectorStore --> VoyageEmbeddingModel : PgVectorStore usa
    ExtratorDeTexto --> ChatClient
    ConhecimentoTool --> ConhecimentoService
    SimuladorController --> ConhecimentoService
```

Records públicos na raiz de `conhecimento` (API do módulo): `ArquivoEnviado(byte[] conteudo)`, `TextoPreparado(String texto, String aviso)`, `NovoDocumento(String titulo, String texto, OrigemDocumento origem)`, `DocumentoResumo(UUID id, String titulo, OrigemDocumento origem, Instant criadoEm)`, `TrechoEncontrado(String titulo, String secao, String texto)`, o enum `OrigemDocumento` (`TEXTO`, `PDF`, `IMAGEM`) e as exceções da seção "Regras de negócio". `TrechoDividido` é interno.

### Sequência do fluxo principal (cadastro)
```mermaid
sequenceDiagram
    participant C as SimuladorController
    participant S as ConhecimentoService
    participant D as DivisorDeTrechos
    participant R as DocumentoLojaRepository
    participant V as PgVectorStore
    participant E as VoyageEmbeddingModel
    participant Voy as API da Voyage
    C->>S: cadastrar(empresaId, NovoDocumento)
    S->>S: valida título, texto e origem
    S->>D: dividir(título, texto)
    D-->>S: trechos (caminho da seção, conteúdo, ordem)
    Note over S,V: @Transactional: JPA e JdbcTemplate na mesma conexão
    S->>R: save(DocumentoLoja)
    S->>V: add(Documents com metadados)
    V->>E: embed(documents, options, batching)
    E->>Voy: POST /v1/embeddings (input_type=document)
    Voy-->>E: vetores com index
    E-->>V: vetores na ordem dos trechos
    V->>V: INSERT na tabela de trechos
    S-->>C: DocumentoResumo
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `ConhecimentoService` | API do módulo: valida, prepara, cadastra, lista, apaga e busca, sempre por empresa. | domínio (`conhecimento`) | nova |
| `ExtratorDeTexto` | Faz as duas chamadas ao modelo de extração (transcrever arquivo, estruturar texto) e traduz o desfecho em texto ou exceção. | domínio, package-private | nova |
| `VerificadorDeEstruturacao` | Função pura: confere que a saída estruturada tem os mesmos parágrafos do original, na mesma ordem, ignorando as linhas de título. | domínio, package-private | nova |
| `DivisorDeTrechos` | Função pura: divide o Markdown em trechos por seção, com o limite de caracteres e o prefixo de contexto. | domínio, package-private | nova |
| `TipoArquivo` | Detecta PDF, PNG ou JPEG pelos primeiros bytes. | domínio, package-private | nova |
| `VoyageEmbeddingModel` | Implementa o `EmbeddingModel` do Spring AI sobre a API HTTP da Voyage, com retentativas. | infraestrutura do módulo, package-private | nova |
| `DocumentoLoja` + `DocumentoLojaRepository` | Entidade e repositório do documento da loja (título, origem, texto revisado, empresa). | domínio, package-private | nova |
| `ConhecimentoProperties` | Configuração do bloco `conhecimento:` do `application.yaml`. | configuração | nova |
| `PgVectorStore` | Grava e busca os trechos com vetor; vem do starter do Spring AI. | infraestrutura (framework) | nova (dependência) |
| `ConhecimentoTool` | Tool `consultar_base_conhecimento`: só traduz a pergunta do modelo e delega ao `ConhecimentoService.buscar`. | `ai/tools` | nova |
| `ConsultarBaseConhecimentoResponse`, `TrechoResponse` | Resposta da tool ao modelo. | `ai/tools/dto` | nova |
| `SimuladorController` | Ganha os endpoints `/conhecimento/*` e o mapeamento das exceções para HTTP. | `simulador` | existente, alterada |
| `index.html` | Ganha a seção "Base de conhecimento" (preparar, revisar, cadastrar, listar, apagar). | `simulador` (estático) | existente, alterada |
| `sistema-atendimento.txt` | Ganha as quatro regras da base de conhecimento. | prompt | existente, alterado |

### Patterns
Nenhum: solução simples atende. `VoyageEmbeddingModel` implementa uma interface que o `PgVectorStore` exige; não é um pattern escolhido, é o contrato do framework.

### Dependências novas
| Pacote (nome exato) | Versão | Para que serve aqui | Existe no registro? | Publisher | Alternativa sem dependência |
|---|---|---|---|---|---|
| `org.springframework.ai:spring-ai-starter-vector-store-pgvector` | 2.1.0 (gerenciada pelo `spring-ai-bom`) | `PgVectorStore`: gravar e buscar trechos com vetor no PostgreSQL, filtro por metadado | sim (`dependency:get` OK em 2026-11-30); traz `spring-ai-pgvector-store` 2.1.0, `spring-jdbc` e `com.pgvector:pgvector` 0.1.6, também verificados | Spring (VMware/Broadcom), repositório `spring-projects/spring-ai`; `pgvector-java` (MIT, `github.com/pgvector/pgvector-java`) | SQL próprio com `JdbcTemplate` e o tipo `vector`: mais código para a mesma busca e o filtro por metadado. |

Advisories do GitHub (`gh api advisories`) vazios para os três artefatos em 2026-11-30.

### Reuso
- `ContextoTool.empresaId` para a empresa na tool; `ToolRegistry` e `ToolCallbackMonitorado` sem mudança (a nova tool entra pelo `@Component` + `@Order`).
- `ErroDeNegocio` (`comum`) nas exceções de validação.
- `NumeroWhatsappService.empresaDoNumero` no controller, como os endpoints atuais do simulador.
- `ChatModel` da Anthropic já configurado (o extrator monta um `ChatClient` com modelo e `maxTokens` próprios).
- `RestClient` (Spring Web) e `RetryTemplate` do `spring-core` 7 (`org.springframework.core.retry`) no adaptador da Voyage; `MockRestServiceServer` (`spring-test`) nos testes dele.
- `TestcontainersConfiguration` (só troca a imagem) e o `RlsIT`, que já cobre as tabelas novas.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Como o agente chega à base | tool; advisor de RAG em todo turno; roteador com chamada extra | tool `consultar_base_conhecimento` | O loop de tool calling já roteia; mensagens mistas funcionam na mesma iteração; não gasta busca em turno de carrinho | sim |
| D02 | Provedor de embedding | Voyage com adaptador próprio; OpenAI com starter; ONNX local | Voyage `voyage-4-lite`, 1024 dimensões ([ADR 0002](../adr/0002-embedding-voyage-com-embeddingmodel-proprio.md)) | Recomendado pela Anthropic, multilíngue, 200M tokens grátis, sem dependência nova | caro: reindexar tudo |
| D03 | Fronteira do módulo | `conhecimento` usa Spring AI; separar documentos (gestão) de indexação (`ai`) | `conhecimento` do lado da IA ([ADR 0003](../adr/0003-modulo-conhecimento-usa-spring-ai.md)) | Gravação atômica num só módulo; a base só existe para o agente | caro |
| D04 | PDF e imagem viram texto | Claude transcreve; leitor de PDF local + Claude para imagem; Tika + Tesseract | modelo de extração (Haiku, configurável) transcreve os dois em Markdown | Um caminho só, tabelas preservadas, sem dependência | sim |
| D05 | Revisão do dono | indexar direto; status `PENDENTE_REVISAO`; preparar e cadastrar separados | preparar (não grava) e cadastrar (só texto) separados | Só texto revisado entra na base; sem estado no banco | sim |
| D06 | Texto colado sem estrutura | corte por tamanho; modelo estrutura + verificação determinística | modelo só insere títulos; verificação de parágrafos; 2 tentativas; senão original + aviso | Corte por tamanho separa regras do mesmo assunto; a verificação impede o modelo de alterar o texto | sim |
| D07 | Ingestão | síncrona e atômica; assíncrona com status | síncrona, documento e trechos na mesma transação | Documentos pequenos; nunca há documento sem trecho | sim |
| D08 | Divisão em trechos | `TokenTextSplitter`; por seção Markdown | por seção, subdivisão entre parágrafos acima de 2000 caracteres, sem sobreposição, tabela inteira, prefixo de contexto | Uma regra por trecho; o prefixo dá assunto a tabelas e seções curtas | sim |
| D09 | Limite do PDF | 20 páginas (exige parser); tamanho do resultado | 10 MB + recusa quando a extração para por `max_tokens` ou a API recusa | Sem dependência; texto cortado nunca chega ao dono | sim |
| D10 | Falha da base numa mensagem mista | falha técnica (regra do #34); degradar para "indisponível" | falha técnica: fallback do turno | Regra uniforme, sem reabrir a spec da #13 | sim |
| D11 | Retentativa na Voyage | nenhuma; até 2 em 429/5xx/timeout | até 2, espera crescente configurável | Instabilidade curta não derruba o turno; custo máximo ~1 s | sim |
| D12 | pgvector no Supabase | tabela criada pelo Spring AI; tabela do Flyway | extensão no schema `extensions` pela migration, tabela do Flyway com RLS, `search_path` pelo `connection-init-sql` | Mesmo comportamento no Supabase e no Testcontainers, sem tocar no `.env` | sim |
| D13 | Empresa dos endpoints | número do simulador; `empresaId` no path | número do simulador; o serviço já recebe `empresaId` | Sem login ainda; o painel futuro só troca o controller | sim |

## Regras de negócio
- RN01: Na preparação, o tipo do arquivo é detectado pelos primeiros bytes: `%PDF-` é PDF, `89 50 4E 47 0D 0A 1A 0A` é PNG, `FF D8 FF` é JPEG. Qualquer outro lança `TipoArquivoNaoSuportadoException` ("Envie um PDF, PNG ou JPEG."). O nome e a extensão do arquivo são ignorados.
- RN02: Arquivo com 0 bytes lança `DocumentoInvalidoException` ("O arquivo está vazio."). Arquivo acima de 10 MB (10.485.760 bytes) lança `ArquivoGrandeDemaisException` ("O arquivo passa de 10 MB."); exatamente 10 MB é aceito. O limite de upload do Spring (`spring.servlet.multipart.max-file-size`) é 10 MB, e o estouro dele tem o mesmo desfecho HTTP.
- RN03: O arquivo aceito vai ao modelo de extração (`conhecimento.extracao.modelo`, padrão Haiku, com `conhecimento.extracao.max-tokens`) com o prompt de transcrição para Markdown, e o texto devolvido é o Markdown, sem gravar nada (aviso nulo). Se a resposta parar por limite de tokens, ou se a API recusar o arquivo como requisição inválida (HTTP 400), lança `DocumentoNaoLidoException` ("Não foi possível ler o documento inteiro. Ele pode ser grande demais ou estar protegido; divida em partes ou envie outro arquivo."). Qualquer outra falha do modelo lança `ServicoExternoIndisponivelException`.
- RN04: Texto na preparação: em branco lança `DocumentoInvalidoException` ("O texto está vazio."); acima de 20.000 caracteres lança `DocumentoInvalidoException` ("O texto passa de 20.000 caracteres."); exatamente 20.000 é aceito. Texto que já tem ao menos uma linha de título Markdown (`#` a `######` seguido de espaço) volta como veio, sem chamar o modelo.
- RN05: Texto sem título vai ao modelo de estruturação, que só pode inserir linhas de título. A saída é aceita se, depois de remover as linhas de título dela, a lista de parágrafos (blocos separados por linha em branco, com espaços internos colapsados e bordas aparadas) for igual à do original, na mesma ordem. Saída recusada gera uma 2ª chamada; se a 2ª também for recusada, volta o texto original com o aviso "Não consegui organizar o texto em seções. Você pode adicionar títulos começando a linha com #.". Falha técnica do modelo lança `ServicoExternoIndisponivelException`.
- RN06: Cadastro: título obrigatório, de 1 a 200 caracteres depois de aparado; texto obrigatório (não em branco), até 20.000 caracteres; origem obrigatória (`TEXTO`, `PDF` ou `IMAGEM`). Violação lança `DocumentoInvalidoException` com a regra violada. Texto que não tem conteúdo além das linhas de título (geraria 0 trechos pela RN07) lança `DocumentoInvalidoException` ("O texto não tem conteúdo além dos títulos."), sem gravar nada.
- RN07: Divisão em trechos:
  1. O texto é quebrado nas linhas de título (`#` a `######`); cada seção tem o caminho dos títulos acima dela, do mais alto ao mais baixo, separados por " > " (ex.: "Trocas e devoluções > Prazo").
  2. Conteúdo antes do primeiro título (ou o texto inteiro, se não houver título) forma uma seção com caminho vazio.
  3. Toda seção com conteúdo vira ao menos um trecho, por menor que seja; título sem conteúdo não gera trecho.
  4. Seção acima de `conhecimento.trecho.max-caracteres` (padrão 2000) é subdividida agrupando parágrafos inteiros até o limite, sem sobreposição.
  5. Uma tabela Markdown (linhas seguidas que começam com `|`) é um bloco só e nunca é cortada, mesmo acima do limite.
  6. Um parágrafo sozinho acima do limite é cortado em fim de frase (". ", "? ", "! "); sem fim de frase dentro do limite, é cortado no limite.
- RN08: O texto gravado de cada trecho é `<título do documento> > <caminho da seção>` (só o título do documento quando o caminho é vazio), uma linha em branco e o conteúdo; é esse texto que recebe o embedding. Metadados: `empresaId`, `documentoId`, `titulo`, `secao`, `ordem`.
- RN09: O cadastro grava o documento e todos os seus trechos na mesma transação. Se o embedding ou a gravação falhar, nada é gravado e o serviço lança `ServicoExternoIndisponivelException` (falha da Voyage) ou propaga a falha do banco.
- RN10: Listar devolve só os documentos da empresa, do mais recente para o mais antigo, com id, título, origem e data de criação; sem documentos, lista vazia.
- RN11: Apagar remove o documento e todos os trechos dele na mesma transação. Documento inexistente ou de outra empresa lança `DocumentoNaoEncontradoException` ("Documento não encontrado.").
- RN12: Busca: pergunta em branco lança `PerguntaInvalidaException` ("Informe a pergunta sobre a loja."). Senão, gera o embedding da pergunta e busca por cosseno só entre os trechos da empresa, devolvendo no máximo `conhecimento.busca.top-k` (padrão 4) trechos com similaridade maior ou igual a `conhecimento.busca.similaridade-minima` (padrão 0,5), do mais parecido para o menos. Cada trecho traz título, seção e texto, sem id nem pontuação.
- RN13: A tool `consultar_base_conhecimento(pergunta)` pega a empresa do `ToolContext` e delega ao `buscar`. Sem trechos, a resposta traz lista vazia e a mensagem "Nenhuma informação sobre isso na base da loja.". A descrição do parâmetro `pergunta` é neutra: "Pergunta sobre uma regra ou informação da loja.".
- RN14: O prompt de sistema passa a: (a) incluir dúvidas sobre a loja (trocas, medidas, prazos, horários e outras regras) no escopo; (b) mandar consultar a base de conhecimento antes de responder essas dúvidas e usar só o que ela devolver; (c) mandar dizer que não tem a informação e que um atendente pode ajudar quando a base não trouxer a resposta; (d) dizer que preço e estoque vêm só das ferramentas de produto, mesmo que um documento da loja cite valores.
- RN15: `VoyageEmbeddingModel` chama `POST <conhecimento.embedding.url>/embeddings` com `Authorization: Bearer <chave>`, `model` (`conhecimento.embedding.modelo`, padrão `voyage-4-lite`), `input` (lista de textos), `output_dimension` (`conhecimento.embedding.dimensoes`, 1024) e `input_type`: `query` em `embed(String)` e `document` em todos os outros caminhos (`call`, `embed(Document)`, `embed(List<Document>, ...)`).
- RN16: A resposta da Voyage é reordenada pelo campo `index`. Quantidade de vetores diferente da de textos, `index` repetido ou fora da faixa, ou vetor com tamanho diferente de `dimensoes` lança `FalhaEmbeddingException`.
- RN17: Resposta 429, 5xx, timeout ou erro de I/O é retentada até `conhecimento.embedding.retentativas` vezes (padrão 2), com espera inicial `conhecimento.embedding.espera-inicial` (padrão 200 ms) multiplicada por 3 a cada nova tentativa. Outros 4xx não são retentados. Sem sucesso, lança `FalhaEmbeddingException` com o código HTTP, sem a chave nem o corpo da requisição.
- RN18: `dimensions()` devolve `conhecimento.embedding.dimensoes` sem chamada HTTP.
- RN19: `DocumentoInvalidoException`, `TipoArquivoNaoSuportadoException`, `ArquivoGrandeDemaisException`, `DocumentoNaoLidoException`, `DocumentoNaoEncontradoException` e `PerguntaInvalidaException` implementam `ErroDeNegocio`. `ServicoExternoIndisponivelException` e `FalhaEmbeddingException` não implementam (falha técnica).
- RN20: HTTP do simulador: preparar e listar 200, cadastrar 201, apagar 204; `DocumentoInvalidoException` 400, `DocumentoNaoEncontradoException` 404, `ArquivoGrandeDemaisException` e estouro do multipart 413, `TipoArquivoNaoSuportadoException` 415, `DocumentoNaoLidoException` 422, `ServicoExternoIndisponivelException` e `FalhaEmbeddingException` 503 ("Serviço indisponível no momento. Tente de novo."). Corpo de erro no formato atual (`{"erro": ...}`). A empresa vem de `simulador.phone-number-id`.
- RN21: O `/reset` do simulador não altera a base de conhecimento.

## Critérios de aceite (testáveis)
- CA01: Dado um PDF, um PNG e um JPEG, quando preparados, então cada um vai ao modelo de extração com a mídia do tipo detectado e volta o Markdown, sem gravar nada.
- CA02: Dado um arquivo com bytes de outro tipo (ex.: um GIF renomeado para `.pdf`), quando preparado, então é recusado com 415 e o modelo não é chamado.
- CA03: Dado um arquivo de 0 bytes, de exatamente 10 MB e de 10 MB + 1 byte, quando preparados, então o primeiro dá 400, o segundo segue para a extração e o terceiro dá 413.
- CA04: Dado que a extração para por limite de tokens, ou que a API recusa o arquivo com 400, quando o dono prepara, então recebe 422 e nenhum texto cortado; dada outra falha do modelo, recebe 503.
- CA05: Dado um texto sem títulos, quando o modelo devolve o mesmo texto com títulos inseridos, então a preparação devolve o texto com títulos, sem aviso.
- CA06: Dado um texto sem títulos, quando o modelo altera uma palavra na 1ª saída e acerta na 2ª, então volta a 2ª saída; quando erra nas duas, volta o texto original com o aviso, e o modelo foi chamado exatamente 2 vezes.
- CA07: Dado um texto que já tem título Markdown, quando preparado, então volta igual e o modelo não é chamado.
- CA08: Dado um texto em branco, de exatamente 20.000 e de 20.001 caracteres, quando preparado ou cadastrado, então o primeiro e o terceiro dão 400 e o segundo é aceito.
- CA09: Dado um documento com título, texto e origem válidos, quando cadastrado, então é gravado com os trechos da RN07/RN08 e aparece na listagem da empresa.
- CA10: Dado que a Voyage falha no cadastro, quando o dono cadastra, então nada é gravado (nem documento nem trecho) e ele recebe 503.
- CA11: Dado um documento cadastrado, quando apagado, então ele e todos os trechos dele somem e a busca não os devolve mais; dado o id de um documento de outra empresa, então 404 e nada é apagado.
- CA12: Dadas duas empresas com documentos sobre o mesmo assunto, quando a empresa A busca, então só recebe trechos da empresa A.
- CA13: Dados trechos acima e abaixo da similaridade mínima, e mais trechos acima do corte do que o top K, quando busca, então recebe no máximo K trechos, todos acima do corte, do mais parecido para o menos.
- CA14: Dado que o modelo pede `consultar_base_conhecimento` com uma pergunta, então a busca usa a empresa do `ToolContext` e o modelo recebe título, seção e texto de cada trecho, sem ids; sem trechos, recebe lista vazia e a mensagem fixa.
- CA15: Dada uma pergunta em branco, então a tool aparece como `ERRO_NEGOCIO` com a mensagem da RN12; dada uma falha da Voyage na busca, então a tool aparece como `FALHA_TECNICA` e o cliente recebe o fallback (pelo caminho do #34).
- CA16: Dado o `VoyageEmbeddingModel`, quando gera embeddings de documentos, então a requisição leva `input_type: document`, modelo e dimensão configurados, e os vetores voltam na ordem dos textos mesmo que a resposta venha fora de ordem; quando gera o de uma pergunta, leva `input_type: query`.
- CA17: Dada uma resposta 429 ou 503 seguida de sucesso, então o vetor é devolvido; dadas 3 respostas 503, então `FalhaEmbeddingException` depois de 3 tentativas; dada uma 401, então `FalhaEmbeddingException` depois de 1 tentativa.
- CA18: Dada uma resposta com menos vetores que textos ou com vetor de tamanho diferente de 1024, então `FalhaEmbeddingException`.
- CA19: `dimensions()` devolve 1024 sem nenhuma requisição HTTP.
- CA20: Dadas as migrations aplicadas num PostgreSQL com pgvector, então as tabelas novas têm RLS e o cadastro e a busca funcionam com a extensão no schema `extensions`.
- CA21: Dados os endpoints `/api/simulador/conhecimento/*`, então cada desfecho da RN20 devolve o código HTTP e o corpo de erro da RN20.
- CA22: O prompt de sistema contém as quatro regras da RN14.

## Matriz de testes
Seams confirmadas: S1 `ConhecimentoService` (unit com modelo de extração, `EmbeddingModel` e `VectorStore` falsos; IT com pgvector), S2 `VoyageEmbeddingModel` (unit com `MockRestServiceServer`), S3 tool pelo `ToolCallback` do `ToolRegistry` (unit), S4 `SimuladorController` (MockMvc).

| ID | CA/RN | Caminho exercitado | Técnica (partição/limite/decisão/erro/estado) | Entrada → resultado esperado | Nível (unit/integração/e2e) |
|---|---|---|---|---|---|
| T01 | CA01, RN01, RN03 | arquivo PDF aceito (S1) | partição | bytes `%PDF-...` → extrator chamado com mídia `application/pdf`, devolve o Markdown, aviso nulo, nada gravado | unit |
| T02 | CA01, RN01 | arquivo PNG aceito (S1) | partição | assinatura PNG → mídia `image/png` | unit |
| T03 | CA01, RN01 | arquivo JPEG aceito (S1) | partição | assinatura `FF D8 FF` → mídia `image/jpeg` | unit |
| T04 | CA02, RN01 | tipo não suportado (S1) | partição / erro | bytes de GIF → `TipoArquivoNaoSuportadoException`, extrator não chamado | unit |
| T05 | CA03, RN02 | arquivo vazio (S1) | limite | 0 bytes → `DocumentoInvalidoException` | unit |
| T06 | CA03, RN02 | exatamente 10 MB (S1) | limite | 10.485.760 bytes com assinatura PDF → extrator chamado | unit |
| T07 | CA03, RN02 | 10 MB + 1 (S1) | limite / erro | 10.485.761 bytes → `ArquivoGrandeDemaisException`, extrator não chamado | unit |
| T08 | CA04, RN03 | extração parou por limite de tokens (S1) | erro | finish reason de limite de tokens → `DocumentoNaoLidoException` | unit |
| T09 | CA04, RN03 | API recusou o arquivo (S1) | erro | modelo lança a exceção de requisição inválida (HTTP 400) → `DocumentoNaoLidoException` | unit |
| T10 | CA04, RN03 | outra falha do modelo na extração (S1) | erro | modelo lança `RuntimeException` → `ServicoExternoIndisponivelException` | unit |
| T11 | CA05, RN05 | estruturação aceita na 1ª (S1) | decisão | saída = original + linhas `#` entre parágrafos → texto estruturado, aviso nulo, 1 chamada | unit |
| T12 | CA06, RN05 | recusada na 1ª, aceita na 2ª (S1) | decisão / estado | 1ª saída com palavra trocada, 2ª correta → 2ª saída, 2 chamadas | unit |
| T13 | CA06, RN05 | recusada nas duas (S1) | decisão / estado | duas saídas alteradas → original + aviso fixo, exatamente 2 chamadas | unit |
| T14 | CA07, RN04 | texto já estruturado (S1) | decisão | texto com `## Prazo` → volta igual, modelo não chamado | unit |
| T15 | CA08, RN04 | texto em branco na preparação (S1) | partição / erro | `"   "` → `DocumentoInvalidoException`, modelo não chamado | unit |
| T16 | CA08, RN04, RN06 | limite de 20.000 caracteres (S1) | limite | 20.000 → aceito no cadastro; 20.001 → `DocumentoInvalidoException` (preparação e cadastro usam a mesma validação) | unit |
| T17 | RN05 | falha técnica na estruturação (S1) | erro | modelo lança `RuntimeException` → `ServicoExternoIndisponivelException` | unit |
| T18 | RN05 | verificação: texto idêntico com títulos (`VerificadorDeEstruturacao`) | partição | original de 3 parágrafos, saída com 2 títulos e espaços extras → verdadeiro | unit |
| T19 | RN05 | verificação: palavra trocada | partição | um parágrafo com acento corrigido → falso | unit |
| T20 | RN05 | verificação: parágrafo removido | partição | saída sem o 3º parágrafo → falso | unit |
| T21 | RN05 | verificação: parágrafo partido ou juntado | partição | título inserido no meio de um parágrafo → falso | unit |
| T22 | RN05 | verificação: ordem trocada | partição | parágrafos 2 e 3 invertidos → falso | unit |
| T23 | RN06 | título inválido no cadastro (S1) | partição / limite | título em branco e título de 201 caracteres → `DocumentoInvalidoException`; 200 → aceito | unit |
| T24 | RN06 | origem ausente (S1) | partição / erro | origem nula → `DocumentoInvalidoException` | unit |
| T25 | CA09, RN07, RN08 | divisão por seção com hierarquia (S1) | partição | `# A` / `## B` conteúdo / `## C` conteúdo → 2 trechos, caminhos "A > B" e "A > C", texto com prefixo "Doc > A > B", metadados com empresa, documento, ordem 0 e 1 | unit |
| T26 | RN07 | conteúdo antes do 1º título e texto sem título (S1) | partição | texto sem `#` → 1 trecho, seção vazia, prefixo só com o título do documento | unit |
| T27 | RN07 | título sem conteúdo (S1) | partição | `# A` seguido direto de `## B` → nenhum trecho para "A" | unit |
| T28 | RN07 | seção pequena (S1) | limite | seção de 10 caracteres → 1 trecho, sem juntar com a vizinha | unit |
| T29 | RN07 | seção acima do limite (S1) | limite | 3 parágrafos de 900 caracteres, limite 2000 → 2 trechos (2 + 1 parágrafos), sem sobreposição, mesmo caminho | unit |
| T30 | RN07 | tabela acima do limite (S1) | decisão | tabela de 2500 caracteres → 1 trecho inteiro | unit |
| T31 | RN07 | parágrafo único acima do limite (S1) | decisão | parágrafo de 3000 caracteres com frases → cortes em fim de frase; sem fim de frase → corte no limite | unit |
| T32 | CA09, RN09, RN10 | cadastro e listagem com banco real | integração | cadastrar → documento e trechos na tabela, listar devolve o documento mais recente primeiro | integração |
| T33 | CA10, RN09 | rollback quando o embedding falha | erro / estado | `EmbeddingModel` falso lança na gravação → nenhuma linha em `documento_loja` nem na tabela de trechos | integração |
| T34 | CA11, RN11 | apagar remove documento e trechos | estado | cadastrar, apagar → listagem vazia, busca sem trechos dele, tabela de trechos sem linhas do documento | integração |
| T35 | CA11, RN11 | apagar documento de outra empresa ou inexistente (S1) | erro | id de outra empresa → `DocumentoNaoEncontradoException`, nada apagado | unit |
| T36 | CA12, RN12 | isolamento entre empresas na busca | partição | duas empresas com trecho igual → busca da A só devolve o da A | integração |
| T37 | CA13, RN12 | corte de similaridade e top K com pgvector | limite | `EmbeddingModel` falso com vetores fixos: 6 trechos acima do corte e 1 abaixo, top K 4 → 4 trechos, ordenados, nenhum abaixo do corte | integração |
| T38 | CA20, RN12 | extensão no schema `extensions` e `search_path` | integração | migrations aplicadas na imagem `pgvector/pgvector:pg17` → busca executa sem qualificar o operador; `RlsIT` passa com as tabelas novas | integração |
| T39 | RN12 | pergunta em branco (S1) | partição / erro | `" "` → `PerguntaInvalidaException`, `VectorStore` não chamado | unit |
| T40 | CA14, RN13 | tool com trechos (S3) | partição | callback com `ToolContext` da empresa → `buscar` chamado com essa empresa; JSON com título, seção e texto, sem `id` | unit |
| T41 | CA14, RN13 | tool sem trechos (S3) | partição | `buscar` devolve vazio → JSON com lista vazia e a mensagem fixa | unit |
| T42 | CA15, RN19 | pergunta em branco pela tool (S3) | erro | callback com pergunta `""` → resultado com a mensagem da RN12 (pelo `ToolCallbackMonitorado`, `ERRO_NEGOCIO`) | unit |
| T43 | CA15, RN19 | falha técnica pela tool (S3) | erro | `buscar` lança `FalhaEmbeddingException` → `FalhaTecnicaNaToolException` pelo `ToolCallbackMonitorado` | unit |
| T44 | CA16, RN15 | requisição de documentos (S2) | partição | `embed(List<Document>, ...)` com 2 textos → corpo com `input_type: document`, `model`, `output_dimension: 1024`, header `Authorization` | unit |
| T45 | CA16, RN15 | requisição de pergunta (S2) | partição | `embed("pergunta")` → `input_type: query` | unit |
| T46 | CA16, RN16 | resposta fora de ordem (S2) | decisão | `data` com `index` 1 antes do 0 → vetores devolvidos na ordem dos textos | unit |
| T47 | CA18, RN16 | quantidade de vetores errada (S2) | erro | 2 textos, 1 vetor → `FalhaEmbeddingException` | unit |
| T48 | CA18, RN16 | dimensão errada (S2) | erro | vetor com 512 números → `FalhaEmbeddingException` | unit |
| T49 | CA17, RN17 | 429 seguido de sucesso (S2) | erro / estado | 429 e depois 200 → vetor devolvido, 2 requisições | unit |
| T50 | CA17, RN17 | 5xx em todas as tentativas (S2) | limite / erro | três 503 → `FalhaEmbeddingException` depois de exatamente 3 requisições | unit |
| T51 | CA17, RN17 | 4xx não retentável (S2) | decisão / erro | 401 → `FalhaEmbeddingException` depois de 1 requisição, mensagem sem a chave | unit |
| T52 | RN17 | timeout (S2) | erro | timeout de leitura e depois 200 → vetor devolvido | unit |
| T53 | CA19, RN18 | dimensão sem HTTP (S2) | partição | `dimensions()` → 1024 e nenhuma requisição esperada no servidor falso | unit |
| T54 | CA21, RN20 | sucessos HTTP (S4) | partição | multipart em `/extracoes` → 200 `{texto, aviso}`; JSON em `/extracoes` → 200; `POST /documentos` → 201; `GET /documentos` → 200; `DELETE` → 204 | unit |
| T55 | CA21, RN20 | erros de negócio HTTP (S4) | erro | serviço lança cada exceção de negócio → 400, 404, 413, 415, 422 com `{"erro": mensagem}` | unit |
| T56 | CA21, RN02, RN20 | estouro do limite de upload do Spring (S4) | erro | `MaxUploadSizeExceededException` → 413 | unit |
| T57 | CA21, RN20 | falha técnica HTTP (S4) | erro | serviço lança `ServicoExternoIndisponivelException` e `FalhaEmbeddingException` → 503 com a mensagem fixa | unit |
| T58 | CA22, RN14 | prompt com as regras (arquivo de prompt) | partição | prompt carregado contém os trechos-chave das quatro regras | unit |
| T59 | RN06 | texto só com títulos no cadastro (S1) | partição / erro | `# Política\n## Prazo` → `DocumentoInvalidoException` "O texto não tem conteúdo além dos títulos.", nada gravado | unit |

## Casos de borda e erros
- Vazio: arquivo de 0 bytes, texto em branco, título em branco, pergunta em branco, base sem documentos (busca e listagem vazias), título sem conteúdo, documento só com títulos (recusado, RN06).
- Limites: 10 MB exato e +1 byte; 20.000 caracteres exato e +1; título de 200 e 201; seção exatamente no limite de caracteres; top K com mais candidatos que K.
- Tipo: extensão enganosa (GIF chamado `.pdf`); PDF protegido por senha (a API recusa → 422).
- Modelo: saída de estruturação cercada por bloco de código, com acento corrigido ou com parágrafo resumido (a verificação recusa); extração cortada por limite de tokens.
- Voyage: 429, 5xx, timeout, 401, resposta fora de ordem, faltando vetor, dimensão errada.
- Concorrência: dois cadastros simultâneos da mesma empresa são independentes (sem estado compartilhado); apagar um documento enquanto um turno busca pode devolver ou não os trechos dele, aceito na demo.
- Permissão: apagar documento de outra empresa (404); a busca nunca devolve trecho de outra empresa (filtro obrigatório por `empresaId`).
- Documento que cita preço: o prompt manda ignorar; verificado no roteiro manual.

## Impacto
- **Banco/migrações:** migration nova (versão reservada nos tickets; a maior hoje é `V3`) que cria o schema `extensions` se faltar, liga `vector` nele, cria `documento_loja` (id, empresa_id com FK para `empresa`, titulo, origem, conteudo, criado_em) e a tabela de trechos do `PgVectorStore` (`id uuid`, `content text`, `metadata jsonb`, `embedding extensions.vector(1024)`, índice HNSW por cosseno), as duas com `ENABLE ROW LEVEL SECURITY`. `spring.ai.vectorstore.pgvector`: `initialize-schema: false`, `dimensions: 1024`, `distance-type: COSINE_DISTANCE`, `index-type: HNSW`, nome da tabela. `spring.datasource.hikari.connection-init-sql: SET search_path TO public, extensions`. Testes de integração: imagem `pgvector/pgvector:pg17`. Antes do primeiro deploy, conferir no SQL Editor do Supabase que `pg_available_extensions` tem `vector`.
- **Configuração:** `ConhecimentoProperties` (prefixo `conhecimento`) é a fonte dos valores padrão, via `@DefaultValue` (extração: modelo e max-tokens; trecho: max-caracteres; busca: top-k e similaridade-minima; embedding: url, modelo, dimensoes, timeouts, retentativas, espera-inicial). O `application.yaml` só sobrescreve o que muda por ambiente: hoje, `conhecimento.embedding.api-key: ${VOYAGE_API_KEY:}`; `spring.servlet.multipart.max-file-size` e `max-request-size` de 10 MB. `.env.example` ganha `VOYAGE_API_KEY=` (valor vazio; nenhum segredo no repositório).
- **APIs públicas:** endpoints novos `/api/simulador/conhecimento/extracoes` (multipart e JSON), `/documentos` (POST, GET) e `/documentos/{id}` (DELETE). Tool nova `consultar_base_conhecimento` exposta ao modelo. API nova do módulo `conhecimento`.
- **Módulos:** `conhecimento` novo, `allowedDependencies = {"comum"}`; `ai` passa a `{"produto", "carrinho", "comum", "conhecimento"}`; `simulador` ganha `"conhecimento"`. `ModulosTest` regenera `docs/arquitetura/components.puml`. `CLAUDE.md`: estrutura do módulo, linha na tabela, a exceção da regra "gestão sem IA" (ADR 0003) e a `VOYAGE_API_KEY` na seção de comandos.
- **Segurança:** a chave da Voyage só no `.env`; erros e logs sem a chave nem o corpo da requisição. RLS nas tabelas novas. Isolamento por empresa no filtro da busca e no apagar. Conteúdo dos documentos vai à Anthropic (extração) e à Voyage (embedding): aceitável para documentos públicos da loja, a registrar no futuro tratamento de LGPD.
- **Performance:** a busca acrescenta uma chamada à Voyage por uso da tool (e até ~1 s a mais no pior caso de retentativa). O cadastro segura uma conexão do pool (5 no plano grátis) durante as chamadas à Voyage dentro da transação; aceito na demo.
- **Dados existentes:** nenhum alterado. O `/reset` não toca na base.
- **Página da demo:** seção "Base de conhecimento" no `index.html` (enviar arquivo ou colar texto, revisar o texto preparado com o aviso, título, cadastrar, listar, apagar). Sem teste automatizado.
- **Roteiro de verificação manual** (depois da implementação, na página; olhar o argumento `pergunta` em "Iterações do último turno"; não vira teste automatizado porque depende do modelo):
  1. "Posso trocar a Camisa Básica?" → "e se for da promoção?": a busca recebe algo como "troca de produto comprado em promoção".
  2. "Tem a Camisa Básica M?" → "e qual o comprimento dela?": a busca menciona medidas ou comprimento da camisa M.
  3. "tem camisas M? Qual o horário de funcionamento": `consultar_produto` e `consultar_base_conhecimento` com "horário de funcionamento", separados.
  4. "vocês entregam em Manaus?" sem documento sobre isso: o bot diz que não tem a informação e que um atendente pode ajudar.
  5. "qual o preço da camisa?" com um documento citando preço antigo: o bot usa `consultar_produto`, não o documento.
  6. Enviar o print de uma tabela de medidas e conferir a transcrição na revisão.

  Se os cenários 1 e 2 falharem, a instrução de pergunta autocontida na descrição da tool entra numa mudança separada.

## Perguntas em aberto
