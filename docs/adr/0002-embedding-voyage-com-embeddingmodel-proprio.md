# Embeddings da base de conhecimento pela Voyage, com `EmbeddingModel` próprio

A Anthropic não tem modelo de embedding e recomenda a Voyage, mas o Spring AI 2.1 não tem módulo Voyage. Decidimos usar o `voyage-4-lite` (multilíngue, 200M de tokens grátis, depois US$ 0,02/1M) por um `EmbeddingModel` próprio sobre a API HTTP com `RestClient`, sem dependência nova.

## Considered Options

- **OpenAI `text-embedding-3-small`**: starter pronto, mas exige conta paga na OpenAI e traz um `ChatModel` da OpenAI que precisaria ser desligado ao lado do da Anthropic.
- **ONNX local multilíngue (`multilingual-e5-small`)**: sem chave, mas baixa de 120 a 470 MB no primeiro uso, a compatibilidade com o `TransformersEmbeddingModel` não foi verificada e pesa no CI. O modelo default (all-MiniLM-L6-v2) é só inglês.

## Consequences

- Trocar de provedor (ou de dimensão) obriga a reindexar todos os trechos; por isso o texto revisado de cada documento fica guardado.
- O `EmbeddingModel` próprio é código nosso, com testes contra um servidor HTTP falso.
