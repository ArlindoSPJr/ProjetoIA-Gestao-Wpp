# O módulo `conhecimento` pode usar o Spring AI

A regra de fronteira diz que os módulos de gestão (`empresa`, `cliente`, `produto`, `carrinho`) não importam `org.springframework.ai`. A base de conhecimento precisa de `VectorStore`, `EmbeddingModel` e do Claude para transformar PDF e imagem em texto. Decidimos que `conhecimento` é um módulo do lado da IA, como o `ai`: guarda os documentos da loja e faz extração, ingestão e busca, expondo um serviço que o `ai` (tool) e o `simulador` (endpoints) usam. A base só existe para o agente consultar; sem a IA ela não tem função no sistema de gestão.

## Considered Options

- **Separar em `conhecimento` (só documentos, sem Spring AI) e indexação/busca no `ai`**: respeita a regra à risca, mas perde a gravação atômica de documento e trechos na mesma transação, espalha a feature em dois módulos e exige evento ou orquestração no endpoint.

## Consequences

- A regra "gestão sem IA" continua valendo para `empresa`, `cliente`, `produto` e `carrinho`; `conhecimento` entra na tabela de módulos como exceção declarada.
- `conhecimento` não depende de `ai`; o `ai` depende de `conhecimento`.
