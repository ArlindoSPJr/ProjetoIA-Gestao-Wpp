# Isolamento por empresa no domínio e no banco (chave estrangeira composta)

O sistema atende várias empresas no mesmo banco, e um dado de uma empresa nunca pode aparecer para outra nem ser usado por ela: formas de entrega e de pagamento, pedidos, conversas e chamados. Decidimos garantir isso em duas camadas. No domínio, toda consulta a essas tabelas filtra por `empresa_id`, e o `empresaId` vem sempre do contexto resolvido pelo sistema (o número de atendimento), nunca do modelo nem do cliente HTTP. No banco, toda referência entre tabelas de empresa usa chave estrangeira composta `(x_id, empresa_id)`, que aponta para um `UNIQUE (id, empresa_id)` na tabela referenciada. Assim, um pedido da empresa A não consegue apontar para uma forma de pagamento, um carrinho ou um cliente da empresa B, mesmo que um bug no código esqueça o filtro.

## Considered Options

- **Só no código (filtro por `empresa_id` nas consultas)**: depende de nenhum desenvolvedor (ou agente) esquecer o filtro. Uma consulta sem filtro grava referência cruzada sem nenhum erro. Rejeitado como camada única.
- **RLS do Postgres com política por empresa (`current_setting('app.empresa_id')`)**: a garantia mais forte, cobre também as leituras. Rejeitado por agora: exige definir a empresa em cada transação, vale para todas as tabelas já existentes (não só as desta feature) e muda a forma como a aplicação se conecta. Fica como evolução futura.

## Consequences

- Toda tabela nova que pertence a uma empresa tem `empresa_id NOT NULL`, `UNIQUE (id, empresa_id)` quando outra tabela a referencia, e chaves estrangeiras compostas para as tabelas de empresa que referencia.
- `cliente` e `carrinho` ganham `UNIQUE (id, empresa_id)` (só a restrição, sem mudar dados; `id` já é único, então nenhuma linha existente viola).
- Referência a dado de outra empresa vira violação de integridade no banco, ou seja, falha técnica. O domínio deve barrar antes, tratando o dado de outra empresa como "não encontrado", sem revelar que ele existe.
- As leituras continuam protegidas só pelo filtro no código. Os testes de integração provam o filtro com dados de duas empresas.
