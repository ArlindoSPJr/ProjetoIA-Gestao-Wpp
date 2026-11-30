# Erro de negócio é marcado no domínio, por uma interface no módulo `comum`

Uma tool do agente precisa separar o erro de negócio (vai para o modelo, que explica ao cliente) da falha técnica (vira fallback e log). Decidimos que cada exceção de domínio declara ser erro de negócio implementando a interface marcadora `ErroDeNegocio`, que mora num módulo `comum` sem dependências, do qual os módulos de gestão podem depender. O módulo `ai` só testa `instanceof ErroDeNegocio`.

## Considered Options

- **Lista das classes de domínio no `ai`**: rejeitada porque cada exceção nova (o pedido vai trazer várias) precisaria ser lembrada no `ai`; esquecer viraria fallback em silêncio.
- **Classe base `ErroDeNegocioException`**: rejeitada porque Java tem herança simples, e exceções de entrada inválida continuam estendendo `IllegalArgumentException`.

## Consequences

- Toda exceção nova que o cliente deve entender implementa `ErroDeNegocio`; a que não implementa é tratada como falha técnica (falha do lado seguro).
- `IllegalArgumentException` genérica, sem o marcador, é falha técnica.
