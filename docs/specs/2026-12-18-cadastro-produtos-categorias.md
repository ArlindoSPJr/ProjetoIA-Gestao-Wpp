# Cadastro de produtos e categorias no painel
Status: aprovada (2026-12-18); RN16 alterada pelo humano em 2026-12-21 (item indisponível removido pelo código no finalizar)

## Problema e objetivo
Hoje o catálogo só existe no seed: para o cliente comprar pelo bot, a empresa precisa conseguir cadastrar os próprios produtos. Esta feature cria, no painel do atendente, o cadastro de **categorias** (tela própria, CRUD), o **catálogo de produtos** (lista com busca, filtros e painel lateral), o **modal de produto** (criar e editar tudo: dados, opções e variantes), o **Ajustar estoque** no painel lateral e a tela **Configurações** com o limite de estoque baixo da empresa. Mudar preço ou desativar uma variante passa a refletir na compra: o cliente nunca compra por preço antigo nem compra o que saiu de venda.

Grill: conversa de 2026-12-18. Protótipo: canvas `LbzmZ7XI1L` do Doop, frames "Categorias · lista + apagar", "Produtos · modal editar produto", "Produtos · novo produto + nova categoria", "Produtos · catálogo + ajustar estoque" e "Configurações · estoque" (o frame antigo "Produtos · editar produto", em página, foi substituído pelo modal).

## Fora do escopo
- Editar itens de um pedido (remover item, mudar quantidade): issue #129, feature seguinte.
- "Reservado em carrinhos" / "em carrinho" por variante: decidido não ter.
- Apagar produto (só desativar). Excluir variante, valor e opção existe, com as regras de RN08.
- Imagens de produto, uso da descrição da categoria pelo bot, formas de entrega e pagamento (#61).
- Histórico de ajustes de estoque.
- Outras configurações da empresa além do limite de estoque baixo (a tabela nasce pronta para recebê-las).
- Login e permissão por atendente (a empresa continua vindo do `EmpresaAtual`).

## Fluxos

### Categoria: criar, editar e apagar
```mermaid
flowchart TD
    A[Tela Categorias: GET /api/categorias] --> B{Ação}
    B -- Nova ou Editar --> C[Modal: nome e descrição]
    C --> D[POST /api/categorias ou PUT /api/categorias/id]
    D --> E{Nome válido? 1 a 60 caracteres}
    E -- não --> E1[400: mensagem no modal]
    E -- sim --> F{Outro nome igual na empresa?<br/>sem maiúsculas, acentos e espaços}
    F -- sim --> F1[409: Já existe a categoria X]
    F -- não --> G{Categoria existe na empresa? só no PUT}
    G -- não --> G1[404: recarrega a lista]
    G -- sim --> H[Grava, fecha o modal, recarrega a lista]
    B -- Apagar --> I{Quantidade de produtos > 0?}
    I -- sim --> J[Confirmação: Tem certeza que deseja apagar essa categoria? Ela possui X itens.]
    I -- não --> K[Confirmação: Tem certeza que deseja apagar essa categoria?]
    J --> L[DELETE /api/categorias/id]
    K --> L
    L --> M{Existe na empresa?}
    M -- não --> G1
    M -- sim --> N[Apaga; produtos dela ficam sem categoria; 204; recarrega]
```

### Produto: criar e editar (modal)
```mermaid
flowchart TD
    A[Novo produto ou Editar produto] --> B[Modal: dados, opções, variantes]
    B --> B1{Nova categoria?}
    B1 -- sim --> B2[Modal de categoria por cima<br/>mesmo fluxo da categoria] --> B3[Categoria criada fica selecionada] --> B
    B1 -- não --> C[POST /api/produtos ou PUT /api/produtos/id]
    C --> D{Produto existe na empresa? só no PUT}
    D -- não --> D1[404: fecha o modal e recarrega a lista]
    D -- sim --> E{Dados válidos? RN04 a RN07}
    E -- não --> E1[400: mensagem no modal, nada gravado]
    E -- sim --> F{Versão igual à do banco? só no PUT}
    F -- não --> F1[409: produto alterado por outra pessoa]
    F -- sim --> G{SKU livre na empresa?}
    G -- não --> G1[409: SKU já usado]
    G -- sim --> H{Alguma variante excluída já foi a carrinho?}
    H -- sim --> H1[409: X já foi vendida, desative em vez de excluir]
    H -- não --> I{Estoque alterado ainda é o que o modal viu?}
    I -- não --> I1[409: o estoque de X mudou]
    I -- sim --> J[Grava tudo numa transação, versão + 1<br/>200/201 com o detalhe; fecha o modal; recarrega lista e painel]
```

### Ajustar estoque (painel lateral)
```mermaid
flowchart TD
    A[Painel do produto: Ajustar estoque] --> B[Modo edição: campo por variante, ativas e inativas]
    B --> C{Algum valor mudou?}
    C -- não --> C1[Salvar desabilitado]
    C -- sim --> D[PUT /api/produtos/id/estoque<br/>só as variantes alteradas, com o valor visto e o novo]
    D --> E{Produto e variantes são da empresa?}
    E -- não --> E1[404: fecha o painel e recarrega a lista]
    E -- sim --> F{Valores de 0 a 99.999?}
    F -- não --> F1[400: mensagem no painel]
    F -- sim --> G{Estoque de cada variante ainda é o visto?}
    G -- não --> G2[409: nada gravado; painel recarrega os valores atuais e mantém o modo edição]
    G -- sim --> H[Grava todos; 200 com o detalhe; sai do modo edição; recarrega a lista]
```

### Item indisponível na compra
```mermaid
flowchart TD
    A[Atendente desativa variante ou produto] --> B[Item já está num carrinho ABERTO ou num pedido]
    B --> C{Onde está?}
    C -- carrinho ABERTO --> D[Resumo marca o item indisponível e o tira do total]
    D --> E{Cliente pede para finalizar}
    E --> F[finalizar_pedido: erro de negócio<br/>X não está mais disponível; remova do carrinho]
    F --> G[Bot avisa o cliente e remove o item] --> H[Finaliza com os itens disponíveis]
    C -- pedido AGUARDANDO_VALIDACAO --> I[Painel do pedido: selo Indisponível · avise o cliente]
    I --> J{Atendente clica Validar}
    J --> K[409: Há itens que não estão mais à venda] --> L[Atendente fala com o cliente e cancela]
    C -- pedido AGUARDANDO_PAGAMENTO ou depois --> M[Só o selo; total gravado não muda]
```

## Design estrutural

### Diagrama de classes (só o que é novo ou alterado)
```mermaid
classDiagram
    class CategoriaService {
        +listar(empresaId) List~CategoriaResumo~
        +criar(empresaId, nome, descricao) CategoriaResumo
        +editar(empresaId, id, nome, descricao) CategoriaResumo
        +apagar(empresaId, id)
    }
    class CadastroProdutoService {
        +listar(empresaId, FiltroCatalogo, pagina) PaginaProdutos
        +detalhar(empresaId, id) Optional~ProdutoDetalhe~
        +criar(empresaId, ProdutoForm) ProdutoDetalhe
        +editar(empresaId, id, ProdutoForm) ProdutoDetalhe
        +ajustarEstoque(empresaId, id, List~AjusteEstoque~) ProdutoDetalhe
    }
    class ProdutoService {
        +resumirVariantes(ids) Map
    }
    class VarianteResumo {
        +boolean vendavel
    }
    class ConfiguracaoEmpresaService {
        +ver(empresaId) ConfiguracaoEmpresa
        +atualizar(empresaId, limiteEstoqueBaixo) ConfiguracaoEmpresa
    }
    class CarrinhoService {
        +ver() CarrinhoResumo
    }
    class ItemCarrinhoResumo {
        +boolean disponivel
    }
    class PedidoService {
        +finalizar()
        +validar()
    }
    class ItemPedido {
        +boolean disponivel
    }
    CategoriaController --> CategoriaService
    ProdutoController --> CadastroProdutoService
    ConfiguracaoController --> ConfiguracaoEmpresaService
    CadastroProdutoService --> CategoriaRepository
    CadastroProdutoService --> ProdutoRepository
    CadastroProdutoService --> VarianteRepository
    CadastroProdutoService --> ConfiguracaoEmpresaService
    CategoriaService --> CategoriaRepository
    CarrinhoService --> ProdutoService
    PedidoService --> CarrinhoService
```

### Sequência do fluxo principal (editar produto)
```mermaid
sequenceDiagram
    ProdutoController->>EmpresaAtual: id()
    ProdutoController->>CadastroProdutoService: editar(empresaId, id, form)
    CadastroProdutoService->>ProdutoRepository: produto da empresa com opções e variantes
    CadastroProdutoService->>CadastroProdutoService: valida RN04 a RN07 (400)
    CadastroProdutoService->>ProdutoRepository: UPDATE versao = versao + 1 WHERE versao = form.versao (409 se 0)
    CadastroProdutoService->>CategoriaRepository: categoria da empresa (400 se não)
    CadastroProdutoService->>VarianteRepository: SKUs usados na empresa (409)
    CadastroProdutoService->>VarianteRepository: variantes excluídas que já estão em item_carrinho (409)
    CadastroProdutoService->>ProdutoRepository: grava dados, opções, valores, variantes novas e alteradas (sem tocar no estoque)
    CadastroProdutoService->>VarianteRepository: UPDATE estoque WHERE estoque = anterior, por variante alterada (409 se 0)
    CadastroProdutoService-->>ProdutoController: ProdutoDetalhe
```

### Responsabilidades
| Classe/Interface | Responsabilidade (1 frase) | Camada | Nova ou existente |
|---|---|---|---|
| `produto.Categoria` / `CategoriaRepository` | Entidade e repositório da categoria (internos), com `nome_normalizado` para a unicidade | domínio/persistência | nova |
| `produto.CategoriaService` | CRUD da categoria por empresa (RN01–RN03) | domínio (API) | nova |
| `produto.CategoriaController` | `GET/POST /api/categorias`, `PUT/DELETE /api/categorias/{id}` | web | nova |
| `produto.CadastroProdutoService` | Catálogo da gestão (ativos e inativos), detalhe, criar, editar e ajustar estoque (RN04–RN14) | domínio (API) | nova |
| `produto.ProdutoController` | `GET/POST /api/produtos`, `GET/PUT /api/produtos/{id}`, `PUT /api/produtos/{id}/estoque` | web | nova |
| `produto` records de API | `CategoriaResumo`, `FiltroCatalogo`, `SituacaoProduto`, `PaginaProdutos`, `ProdutoNaLista`, `ProdutoDetalhe`, `OpcaoDetalhe`, `VarianteDetalhe`, `ProdutoForm`, `OpcaoForm`, `VarianteForm`, `AjusteEstoque` | domínio (API) | novos |
| `produto` exceções | `CategoriaNaoEncontradaException` e `ProdutoNaoEncontradoException` (404), `CadastroInvalidoException` (400), `ConflitoNoCadastroException` (409), todas `ErroDeNegocio` | domínio (API) | novas |
| `produto.Produto`, `Opcao`, `ValorOpcao`, `Variante` | `Produto` troca o texto `categoria` por `categoriaId` e ganha `versao`; `Variante.quantidadeEstoque` deixa de ser gravada pelo Hibernate em UPDATE (D05) | domínio | existentes |
| `produto.ProdutoService` | Busca do bot pontua pelo nome da categoria (tabela); `VarianteResumo` ganha `vendavel` | domínio (API) | existente |
| `empresa.ConfiguracaoEmpresa` (record), entidade e repositório internos | Configuração da empresa (`limite_estoque_baixo`) | domínio | nova |
| `empresa.ConfiguracaoEmpresaService` | Lê e atualiza a configuração da empresa (RN18) | domínio (API) | nova |
| `empresa.ConfiguracaoController` | `GET/PUT /api/empresa/configuracao` | web | nova |
| `carrinho.ItemCarrinhoResumo` / `CarrinhoService` | Item ganha `disponivel`; o total soma só os disponíveis (RN15) | domínio | existentes |
| `pedido.ItemPedido` / `PedidoService` | Item ganha `disponivel`; `finalizar` remove os itens indisponíveis e recusa (RN16); `validar` recusa item indisponível (RN17); exceção nova `ItensIndisponiveisException` (`ErroDeNegocio`, 409 no controller) | domínio | existentes |
| `ai.tools.CarrinhoTool` (DTO) e `sistema-atendimento.txt` | O resumo do carrinho para o modelo mostra o item indisponível; o prompt manda avisar e remover | IA | existentes |
| `frontend`: `CategoriasPage`, `ProdutosPage`, `ConfiguracoesPage`, componentes e hooks | Telas do protótipo (lista do Doop de componentes abaixo) | front | novos |

Componentes de front com os nomes do protótipo: `Modal`, `Aviso`, `CategoriaRow`, `ProdutoRow`, `VarianteRow`, `EstoqueEditRow`, `FiltroSelect`, `SearchField`, `FormSection`, `Toggle`, `OpcaoEditor`, `ValorChip`, `VarianteEditRow` (novos no `frontend/src/components/`); reaproveitados: `Sidebar`, `NavItem` (ganha os ícones `produtos`, `categorias` e `config`), `PageHeader`, `PanelHeader`, `Segmented`, `Button`, `Badge`, `TextField`, `ResumoTotal`, `InfoRow`, `CartItem` (ganha o selo "Indisponível").

### Patterns
Nenhum: solução simples atende. Cada controller chama o serviço do próprio módulo; o salvamento do produto é um método de serviço que compara o formulário com o que está no banco.

### Dependências novas
Nenhuma.

### Reuso
- `EmpresaAtual` (empresa da requisição), `ErroDeNegocio` (marcador), o padrão `{"erro": ...}` dos controllers e o `useSecao` do front (busca com chave, resposta atrasada descartada).
- A normalização sem acento e minúsculas que o `ProdutoService` já usa na busca do bot (RN09 antiga) serve para o nome da categoria, a busca do catálogo e o SKU.
- `VarianteRepository.baixarEstoque`/`devolverEstoque` (UPDATE atômicos) continuam os únicos caminhos do carrinho.
- Paginação do `PedidoController` (10 por página, páginas a partir de 0) e o rodapé "11–20 de 37" da aba Pedidos.

## Decisões importantes
| # | Decisão | Opções consideradas | Escolha | Motivo | Reversível? |
|---|---------|---------------------|---------|--------|-------------|
| D01 | Onde mora a categoria | módulo novo; dentro do `produto` | dentro do `produto` | é parte do catálogo; um módulo separado só criaria uma fronteira sem regra própria | sim |
| D02 | Categoria no produto | obrigatória; opcional | opcional (`categoria_id` nulo), FK composta com a empresa (ADR 0006), `ON DELETE SET NULL` | pedido do humano; apagar categoria deixa produtos sem categoria | sim |
| D03 | Migração do texto `produto.categoria` | descartar; criar categorias a partir dele | criar uma categoria por empresa e texto (`initcap(btrim(texto))`), ligar os produtos e remover a coluna | o seed tem os textos e a busca do bot pontua por eles | não (a coluna sai) |
| D04 | Consultas do bot x da gestão | uma só com filtro; separadas | separadas: `ProdutoService` (bot, só ativos) intacto; `CadastroProdutoService` (gestão, ativos e inativos) | pedido do humano; o bot nunca pode ver inativo por engano | sim |
| D05 | Salvar sem sobrescrever estoque | carregar e salvar a entidade inteira; estoque só por UPDATE nativo | `quantidade_estoque` com `updatable = false` no Hibernate; muda só por UPDATE atômico (carrinho) e condicional (ajuste e edição) | sem isso, mudar o preço regrava o estoque lido e apaga um "adicionar ao carrinho" simultâneo | sim |
| D06 | Concorrência no ajuste e na edição do estoque | valor absoluto sem checagem; diferença (delta); absoluto com checagem otimista | absoluto com `UPDATE ... WHERE quantidade_estoque = <anterior>`; qualquer falha = 409 e nada gravado | o atendente grava exatamente o número que digitou, ou fica sabendo que mudou | sim |
| D07 | Dois atendentes editando o mesmo produto | último vence; versão otimista | coluna `versao` no produto; o PUT envia a versão lida; diferente = 409 | evita apagar a edição do outro sem aviso | sim |
| D08 | Remover coisas no editor | arquivar (soft delete); apagar de verdade com restrição | só ativo/inativo; excluir variante ou valor apaga de verdade e é recusado (409) se a variante já esteve em algum carrinho | pedido do humano ("arquivado gera confusão"); o pedido antigo não pode perder o item | não (dado apagado) |
| D09 | Saber se a variante já foi a um carrinho | `produto` depender de `carrinho` (ciclo); deixar o FK recusar e traduzir o erro; consulta só leitura em `item_carrinho` no repositório do `produto` | consulta nativa só leitura em `item_carrinho` no `VarianteRepository`, documentada | o ciclo é proibido; o erro do FK não diz qual variante; a consulta é a mesma regra que o FK já garante | sim |
| D10 | Item que saiu de venda no carrinho | sair do carrinho sozinho (evento); ficar marcado indisponível | fica, com `disponivel = false`, fora do total; `finalizar` recusa | transparente para o cliente; sem evento entre módulos; regra num lugar só (`VarianteResumo.vendavel`) | sim |
| D11 | Item indisponível no pedido | editar pedido agora; bloquear validar | `validar` recusa (409) em `AGUARDANDO_VALIDACAO`; depois, só o selo; editar itens é a #129 | a edição de pedido tem regras próprias e outro grill | sim |
| D12 | Preço depois da validação | recalcular; manter o gravado | manter o `valor_total` gravado | o cliente já recebeu o valor para pagar | sim |
| D13 | Limite de estoque baixo | fixo no código; por empresa | tabela `empresa_configuracao` (1:1, módulo `empresa`), padrão 3, 0 desliga | pedido do humano; outras configurações virão para a mesma tabela | sim |
| D14 | Unicidade do nome da categoria | índice com `unaccent` (não é `IMMUTABLE`); coluna normalizada | coluna `nome_normalizado` preenchida pelo serviço + `UNIQUE (empresa_id, nome_normalizado)` | o índice funcional exigiria uma função imutável própria; a coluna é simples e testável | sim |
| D15 | Variantes de um produto | todas as combinações obrigatórias; subconjunto | cada variante tem um valor de cada opção, sem combinação repetida, mas nem toda combinação precisa existir | o atendente pode excluir uma combinação que não vende (ex.: Areia · G) | sim |
| D16 | Dependência nova entre módulos | — | `produto` passa a depender de `empresa` (`EmpresaAtual` e a configuração) | os controllers de gestão pegam a empresa do `EmpresaAtual`; `empresa` não depende de ninguém, sem ciclo | sim |
| D17 | Erros do cadastro | uma exceção por regra; poucas exceções com mensagem | 404 por recurso (`CategoriaNaoEncontradaException`, `ProdutoNaoEncontradoException`), `CadastroInvalidoException` (400) e `ConflitoNoCadastroException` (409), com a mensagem que o painel mostra | o painel só precisa do status e do texto | sim |

## Regras de negócio
- **RN01 (categoria):** nome obrigatório, de 1 a 60 caracteres depois de tirar os espaços das pontas; descrição opcional, até 300 caracteres (vazia vira nula). O nome é único na empresa comparando a forma normalizada (minúsculas, sem acento, espaços das pontas removidos e espaços internos reduzidos a um). Duplicado = 409 "Já existe a categoria “<nome existente>”.".
- **RN02 (apagar categoria):** apaga a categoria e deixa seus produtos sem categoria (não apaga produtos). A lista de categorias traz `quantidadeProdutos` (ativos e inativos), usada na confirmação. Categoria inexistente ou de outra empresa = 404.
- **RN03 (categoria do produto):** opcional. Se informada, precisa existir na empresa; senão 400 "Categoria não encontrada.".
- **RN04 (dados do produto):** nome obrigatório, de 1 a 120 caracteres (sem espaços nas pontas); descrição opcional, até 2.000. Produto ativo precisa de pelo menos uma variante ativa; senão 400 "Um produto ativo precisa de pelo menos uma variante ativa.".
- **RN05 (opções):** até 3 opções por produto; nome da opção obrigatório (até 30) e único no produto (normalizado); cada opção tem de 1 a 20 valores; valor obrigatório (até 30) e único na opção (normalizado). A ordem da lista é a posição.
- **RN06 (variantes):** cada variante tem exatamente um valor de cada opção, na ordem das opções; não há duas variantes com a mesma combinação. Produto sem opção tem exatamente uma variante. Até 100 variantes. Preço de R$ 0,01 a R$ 99.999,99 com até 2 casas; estoque inteiro de 0 a 99.999; SKU opcional, até 40 caracteres, único na empresa entre todas as variantes (comparação normalizada); SKU repetido = 409 "O SKU <sku> já é usado por <variante>.". Violação das demais regras = 400 com a primeira regra violada.
- **RN07 (mudar opções na edição):** uma opção nova num produto com variantes existentes é aceita quando cada variante existente traz um valor dela (o modal pede o valor que as existentes recebem; as combinações novas viram variantes com estoque 0). Excluir uma opção existente só é aceito se ela tinha um único valor no banco; senão 400 "Remova os valores da opção <nome> antes de excluí-la.". Renomear opção ou valor mantém o id e as variantes.
- **RN08 (excluir):** variante ausente do formulário de edição é apagada; valor ausente apaga as variantes dele. Se alguma variante a apagar já esteve em algum carrinho (qualquer status), o salvamento inteiro é recusado: 409 "<Variante> já foi vendida; desative-a em vez de excluir.".
- **RN09 (estoque na edição):** variante nova grava o estoque informado. Variante existente só tem o estoque regravado se `estoque` difere de `estoqueAnterior` (o valor que o modal viu), por `UPDATE ... WHERE quantidade_estoque = estoqueAnterior`; se nenhuma linha muda, 409 "O estoque de <variante> mudou enquanto você editava (agora <n>).", nada é gravado. Salvar nunca regrava o estoque de variante que o atendente não mudou (D05).
- **RN10 (versão):** o detalhe traz `versao`; o PUT a envia; diferente da do banco = 409 "Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.". Cada edição bem-sucedida soma 1. O ajuste de estoque (RN11) não muda a versão.
- **RN11 (ajustar estoque):** recebe uma lista não vazia de `{varianteId, estoqueAnterior, estoqueNovo}` de variantes do produto (ativas ou inativas), estoque novo de 0 a 99.999. Tudo ou nada: cada uma por UPDATE condicional (RN09); a primeira que falhar dá 409 com o nome e o valor atual, e nada é gravado. Variante que não é do produto = 404; lista vazia, repetida ou fora da faixa = 400.
- **RN12 (catálogo da gestão):** traz produtos ativos e inativos da empresa. Busca (opcional, sem acento e sem maiúsculas) no nome do produto, no SKU e nos valores das opções. Filtro de categoria: todas (ausente), uma categoria (id) ou `sem` (sem categoria). Aba `situacao`: todos (ausente), `ESTOQUE_BAIXO` ou `ESGOTADO`; estas duas só trazem produtos ativos. 10 por página, páginas a partir de 0, ordem pelo nome normalizado e depois id. Página além do fim = lista vazia com o total. Parâmetro inválido (situação fora do enum, página negativa ou não numérica, categoria malformada) = 400.
- **RN13 (situação do produto):** `INATIVO` se o produto está inativo; senão `ESGOTADO` se todas as variantes ativas têm estoque 0; senão `ESTOQUE_BAIXO` se alguma variante ativa tem estoque de 1 até o limite da empresa (limite 0 desliga); senão `EM_ESTOQUE`. Na linha: quantidade de variantes ativas, unidades (soma do estoque das ativas), preço (mínimo e máximo das ativas; igual = um valor só; sem ativa = nulo), nome da categoria (nulo sem categoria) e os nomes das opções.
- **RN14 (busca do bot):** o `ProdutoService` continua só com produtos e variantes ativos; a pontuação que usava o texto `categoria` passa a usar o nome da categoria do produto.
- **RN15 (item indisponível no carrinho):** variante inativa ou de produto inativo é **indisponível** (`VarianteResumo.vendavel = false`). No resumo do carrinho (bot, painel e pedido) o item aparece com `disponivel = false` e fica fora do `total`. Remover o item continua funcionando e devolve o estoque. `adicionar` já recusa variante indisponível (regra existente). O preço é sempre o atual.
- **RN16 (finalizar com item indisponível):** `finalizar` remove do carrinho os itens indisponíveis, devolvendo o estoque, e recusa com `ItensIndisponiveisException` (erro de negócio) "<nomes> não está(ão) mais disponível(is) e foi(ram) removido(s) do seu carrinho. Mostre o carrinho atualizado e peça a confirmação do cliente antes de finalizar.", antes das pendências de RN02 do fluxo de pedido. A remoção vale mesmo com a recusa (a exceção não desfaz a transação). Nenhum pedido é criado nessa chamada: o cliente confirma o carrinho atualizado e o bot chama `finalizar_pedido` de novo. A mensagem volta ao modelo, que a repassa ao cliente; o prompt não manda remover o item.
- **RN17 (item indisponível no pedido):** o detalhe do pedido marca `disponivel` em cada item. `validar` em `AGUARDANDO_VALIDACAO` com item indisponível = 409 "Há itens que não estão mais à venda: <nomes>.", checado depois do status e antes do frete. Em `AGUARDANDO_PAGAMENTO`, `CONCLUIDO` e `CANCELADO` nada muda além do selo; o `valor_total` gravado vale.
- **RN18 (configuração):** cada empresa tem uma linha em `empresa_configuracao` com `limite_estoque_baixo` inteiro de 0 a 9.999, padrão 3. `GET /api/empresa/configuracao` devolve `{limiteEstoqueBaixo}`; `PUT` com o mesmo corpo grava; fora da faixa, ausente ou não inteiro = 400.
- **RN19 (isolamento):** a empresa vem sempre do `EmpresaAtual`; categoria, produto e variante de outra empresa respondem 404, como se não existissem. Id malformado no caminho = 400. Erros com corpo `{"erro": "..."}`.

## Critérios de aceite (testáveis)
- **CA01:** Dado nenhuma categoria "Camisas", quando o atendente cria "  Camisas " com descrição vazia, então a categoria aparece na lista como "Camisas", descrição nula e 0 produtos.
- **CA02:** Dado a categoria "Camisas", quando o atendente cria ou renomeia outra para "camisas" ou "Camísas", então recebe 409 com a mensagem do nome existente e nada muda; renomear a própria "Camisas" para "CAMISAS" é aceito.
- **CA03:** Dado a categoria "Camisas" com 3 produtos, quando o atendente apaga, então vê "Tem certeza que deseja apagar essa categoria? Ela possui 3 itens." e, confirmando, a categoria some e os 3 produtos ficam sem categoria; categoria vazia mostra a confirmação sem a frase "Ela possui".
- **CA04:** Dado o modal de produto aberto, quando o atendente cria uma categoria pelo "+ Nova categoria", então ela fica selecionada no produto sem fechar o modal.
- **CA05:** Dado um produto novo sem opções com uma variante (preço 49,90, estoque 20), quando o atendente cria, então ele aparece no catálogo como `EM_ESTOQUE`, 1 variante, 20 unidades, e o bot o encontra pela busca.
- **CA06:** Dado um produto com Cor (3 valores) e Tamanho (3 valores), quando o atendente acrescenta "GG" e salva, então surgem as 3 variantes GG com estoque 0 (ou o que foi digitado), e as antigas mantêm o estoque.
- **CA07:** Dado um produto com variantes, quando o atendente acrescenta a opção "Tecido" com o valor "Algodão" para as existentes, então as variantes passam a "… · Algodão" mantendo id, estoque e histórico.
- **CA08:** Dado a variante "Preta · GG" que já esteve num carrinho, quando o atendente a exclui (ou o valor GG) e salva, então recebe 409 "Preta · GG já foi vendida; desative-a em vez de excluir." e nada é gravado; uma variante que nunca foi a carrinho é apagada.
- **CA09:** Dado o modal aberto com o estoque 14 de "Preta · M", quando um cliente adiciona 1 ao carrinho e o atendente salva mudando só o preço, então o estoque fica 13 (não volta a 14).
- **CA10:** Dado o modal aberto com o estoque 14, quando um cliente adiciona 1 ao carrinho e o atendente salva com estoque 20, então recebe 409 do estoque e nada é gravado.
- **CA11:** Dado dois atendentes com o mesmo produto aberto, quando o segundo salva depois do primeiro, então recebe 409 de versão e nada do segundo é gravado.
- **CA12:** Dado o painel em Ajustar estoque, quando o atendente muda 2 variantes e salva, então as duas gravam e o painel sai do modo edição com os novos valores; se uma delas mudou no meio, recebe 409, nada é gravado e o painel mostra os valores atuais, ainda em modo edição.
- **CA13:** Dado o limite 3, quando o catálogo é aberto na aba "Estoque baixo", então aparecem só os produtos ativos com alguma variante ativa de 1 a 3 unidades; com limite 0, a aba fica vazia; mudar o limite em Configurações muda a aba.
- **CA14:** Dado produtos de duas categorias e um sem categoria, quando o atendente filtra por categoria, por "Sem categoria" e busca por SKU ou valor de opção, então a lista e o total refletem a combinação dos filtros, 10 por página.
- **CA15:** Dado "Areia · G" no carrinho aberto de um cliente, quando o atendente a desativa, então o resumo do carrinho (bot e painel) mostra o item indisponível fora do total, o `finalizar_pedido` remove o item do carrinho e é recusado com a mensagem de RN16, e o finalizar seguinte, sem item indisponível, funciona.
- **CA16:** Dado um pedido `AGUARDANDO_VALIDACAO` com item que ficou inativo, quando o atendente abre o pedido, então o item mostra "Indisponível · avise o cliente" e Validar recebe 409; com o pedido em `AGUARDANDO_PAGAMENTO`, só o selo aparece e o total não muda.
- **CA17:** Dado um produto inativo, quando o cliente pergunta por ele, então o bot não o encontra; no catálogo da gestão ele aparece em Todos com `INATIVO`.
- **CA18:** Dado uma categoria, produto ou variante de outra empresa, quando o painel pede, edita, apaga ou ajusta, então recebe 404.

## Matriz de testes
| ID | CA/RN | Caminho exercitado | Técnica | Entrada → resultado esperado | Nível |
|---|---|---|---|---|---|
| T01 | CA01, RN01 | criar categoria válida (nome com espaços, descrição vazia) | partição | "  Camisas ", "" → nome "Camisas", descrição nula | unit (S1) |
| T02 | RN01 | nome vazio ou só espaços | partição | "   " → 400 | unit (S1) |
| T03 | RN01 | limite do nome | limite | 60 caracteres → aceito; 61 → 400 | unit (S1) |
| T04 | RN01 | limite da descrição | limite | 300 → aceito; 301 → 400 | unit (S1) |
| T05 | CA02, RN01 | nome duplicado por acento/maiúscula ao criar | decisão | "Camísas" com "Camisas" existente → 409 | unit (S1) |
| T06 | CA02, RN01 | renomear para o próprio nome em outra caixa | decisão | "Camisas" → "CAMISAS" na mesma → aceito | unit (S1) |
| T07 | RN02 | editar/apagar categoria inexistente | erro | id desconhecido → 404 | unit (S1) |
| T08 | CA03, RN02 | apagar categoria com produtos | estado | 3 produtos → 204; produtos com categoria nula | integração (S3) |
| T09 | RN02 | lista com quantidade de produtos (ativos e inativos), ordem por nome | partição | 2 ativos + 1 inativo → `quantidadeProdutos` 3; ordem alfabética normalizada | integração (S3) |
| T10 | CA18, RN19 | categoria de outra empresa no PUT/DELETE | erro | id da empresa B → 404, nada muda | integração (S3) |
| T11 | CA02 | unicidade garantida pelo banco (corrida) | erro | duas criações "Camisas" simultâneas → uma 201, outra 409 | integração (S3) |
| T12 | CA05, RN04, RN06 | criar produto sem opção com 1 variante | partição | 1 variante → 201, detalhe com versão 0 e situação `EM_ESTOQUE` | unit (S2) |
| T13 | RN04 | nome do produto vazio / 121 caracteres | limite | "" → 400; 120 → aceito; 121 → 400 | unit (S2) |
| T14 | RN04 | produto ativo sem variante ativa | decisão | ativo + todas inativas → 400; inativo + todas inativas → aceito | unit (S2) |
| T15 | RN03 | categoria de outra empresa ou inexistente no produto | erro | categoriaId desconhecido → 400 "Categoria não encontrada." | unit (S2) |
| T16 | RN03 | produto sem categoria | partição | categoriaId nulo → aceito, categoria nula no detalhe | unit (S2) |
| T17 | RN05 | quarta opção | limite | 3 opções → aceito; 4 → 400 | unit (S2) |
| T18 | RN05 | opção sem valor / 21 valores | limite | 0 valores → 400; 20 → aceito; 21 → 400 | unit (S2) |
| T19 | RN05 | nome de opção repetido / valor repetido na opção | erro | "Cor" e "cor" → 400; "P" e "p" na mesma opção → 400 | unit (S2) |
| T20 | RN06 | variante sem valor de uma opção ou com valor inexistente | erro | 2 opções, variante com 1 valor → 400 | unit (S2) |
| T21 | RN06 | combinação repetida | erro | duas "Preta · M" → 400 | unit (S2) |
| T22 | RN06 | produto sem opção com 2 variantes | erro | 0 opções, 2 variantes → 400 | unit (S2) |
| T23 | RN06 | limite de variantes | limite | 100 → aceito; 101 → 400 | unit (S2) |
| T24 | RN06 | limites do preço | limite | 0,00 → 400; 0,01 → aceito; 99.999,99 → aceito; 100.000,00 → 400; 3 casas → 400 | unit (S2) |
| T25 | RN06 | limites do estoque | limite | -1 → 400; 0 e 99.999 → aceitos; 100.000 → 400 | unit (S2) |
| T26 | RN06 | SKU repetido na empresa (outro produto) e no mesmo formulário | erro | "CB-01" já usado → 409; mesmo SKU em duas variantes do form → 409; SKU vazio em várias → aceito | integração (S3) |
| T27 | CA06, RN07 | acrescentar valor numa opção existente | estado | +"GG" → 3 variantes novas; antigas com mesmo id e estoque | unit (S2) |
| T28 | CA07, RN07 | acrescentar opção com valor para as existentes | estado | +Tecido/Algodão → variantes antigas mantêm id e ganham o valor | unit (S2) |
| T29 | RN07 | acrescentar opção sem valor para alguma existente | erro | variante existente sem valor de Tecido → 400 | unit (S2) |
| T30 | RN07 | excluir opção com 1 valor x com vários | decisão | opção com 1 valor ausente → aceito, variantes perdem o valor; com 3 → 400 | unit (S2) |
| T31 | RN07 | renomear opção e valor | estado | "Cor"→"Cores", "Preta"→"Preto" → mesmos ids, variantes intactas | unit (S2) |
| T32 | CA08, RN08 | excluir variante que nunca foi a carrinho | estado | variante ausente do form → apagada | integração (S3) |
| T33 | CA08, RN08 | excluir variante (ou valor) que já foi a carrinho | erro | variante em item_carrinho CONVERTIDO → 409 com o nome; nada gravado (dados nem outras variantes) | integração (S3) |
| T34 | CA09, RN09, D05 | salvar sem mudar estoque não regrava o estoque | estado | estoque 14 → carrinho baixa para 13 → PUT só com preço → estoque 13 | integração (S3) |
| T35 | CA10, RN09 | estoque alterado no meio da edição | erro | estoqueAnterior 14, banco 13, estoque 20 → 409 e preço/nome não gravados | integração (S3) |
| T36 | RN09 | estoque alterado sem conflito | estado | estoqueAnterior 14 = banco, estoque 20 → 20 | unit (S2) |
| T37 | CA11, RN10 | versão diferente | erro | versao 3 com banco em 4 → 409 | integração (S3) |
| T38 | RN10 | edição incrementa a versão | estado | PUT com versao 4 → detalhe com versao 5 | unit (S2) |
| T39 | RN19 | PUT/GET de produto de outra empresa ou inexistente | erro | id da empresa B → 404 | integração (S3) |
| T40 | CA12, RN11 | ajustar estoque de duas variantes | estado | 2 ajustes coerentes → 200, ambos gravados, versão igual | integração (S3) |
| T41 | CA12, RN11 | ajuste com uma variante mudada no meio | erro | 2 ajustes, 2º com anterior desatualizado → 409; 1º também não gravado | integração (S3) |
| T42 | RN11 | ajuste de variante inativa | partição | variante inativa → gravado | unit (S2) |
| T43 | RN11 | lista vazia, variante repetida, fora da faixa | erro | [] → 400; mesma variante 2x → 400; 100.000 → 400 | unit (S2) |
| T44 | RN11, RN19 | variante de outro produto ou outra empresa | erro | varianteId alheio → 404 | unit (S2) |
| T45 | RN13 | situação `INATIVO` | decisão | produto inativo com estoque → `INATIVO` | unit (S2) |
| T46 | RN13 | situação `ESGOTADO` | decisão | todas ativas com 0 (inativa com 5) → `ESGOTADO` | unit (S2) |
| T47 | RN13 | limite do estoque baixo | limite | limite 3: variante ativa com 3 → `ESTOQUE_BAIXO`; com 4 → `EM_ESTOQUE`; inativa com 1 → não conta | unit (S2) |
| T48 | RN13 | limite 0 desliga | decisão | limite 0, variante com 1 → `EM_ESTOQUE` | unit (S2) |
| T49 | RN13 | resumo da linha (variantes, unidades, preço faixa/único/nulo, categoria) | partição | preços 89,90 e 99,90 → faixa; iguais → um; sem ativa → nulo | unit (S2) |
| T50 | CA14, RN12 | busca por nome, SKU e valor de opção, sem acento | partição | "calca" acha "Calça"; "CB-PRE" acha pelo SKU; "areia" acha pelo valor | unit (S2) |
| T51 | CA14, RN12 | filtro de categoria: id, `sem`, ausente | partição | cada forma → só os produtos daquele filtro | unit (S2) |
| T52 | CA13, RN12 | abas ESTOQUE_BAIXO e ESGOTADO excluem inativos | decisão | inativo esgotado → fora de `ESGOTADO`; presente em todos | unit (S2) |
| T53 | RN12 | paginação, ordem e total | limite | 11 produtos → página 0 com 10, página 1 com 1, página 2 vazia com total 11; ordem por nome normalizado | integração (S3) |
| T54 | RN12 | parâmetros inválidos | erro | situacao=X, pagina=-1, pagina=a, categoria malformada → 400 | integração (S3) |
| T55 | CA17, RN14 | bot não vê inativo e pontua pela categoria | decisão | produto inativo → fora da busca; termo = nome da categoria → produto encontrado | unit (S2) |
| T56 | RN18 | configuração: ler, gravar e limites | limite | GET → 3; PUT 0 e 9.999 → aceitos; -1, 10.000, ausente, "a" → 400 | integração (S3) |
| T57 | RN18 | configuração por empresa | partição | PUT na empresa A não muda a B | integração (S3) |
| T58 | CA15, RN15 | resumo do carrinho com item indisponível | decisão | item de variante inativa → `disponivel` falso, fora do total; produto inativo → idem | unit (S4) |
| T59 | CA15, RN16 | finalizar com item indisponível | erro | carrinho com 1 indisponível e 1 disponível → `ItensIndisponiveisException` com o nome, o indisponível sai do carrinho com o estoque devolvido, o disponível fica, nenhum pedido criado; sem indisponível → segue | unit (S4) |
| T60 | CA16, RN17 | validar com item indisponível | erro | `AGUARDANDO_VALIDACAO` + item inativo → 409 com o nome, depois da checagem de status | unit (S4) |
| T61 | CA16, RN17 | detalhe do pedido marca indisponível sem mudar total gravado | estado | `AGUARDANDO_PAGAMENTO` com item inativo → `disponivel` falso, `total` = `valor_total` | unit (S4) |
| T62 | CA15 | tool do carrinho devolve o item indisponível ao modelo | partição | resumo com item indisponível → DTO com o item marcado | unit (S4) |
| T63 | D03 | migration: texto vira categoria e coluna sai | estado | seed com 'camisa' em 2 produtos → 1 categoria "Camisa" ligada aos 2; produto com texto nulo → sem categoria; coluna `categoria` inexistente | integração (S5) |
| T64 | RN18 | migration cria configuração para toda empresa | estado | empresas existentes → uma linha cada com limite 3; RLS ligada nas tabelas novas | integração (S5) |
| T65 | CA01, CA02 | tela Categorias: criar e editar pelo modal, 409 no modal | e2e de componente | POST 409 → mensagem no modal, modal aberto; 201 → fecha e recarrega | front (S6) |
| T66 | CA03 | confirmação de apagar com e sem produtos | decisão | 3 produtos → texto com "Ela possui 3 itens."; 0 → sem a frase; confirmar → DELETE e recarga | front (S6) |
| T67 | CA04 | nova categoria dentro do modal de produto | estado | cria → categoria selecionada, modal de produto continua aberto | front (S6) |
| T68 | CA05, CA06 | modal de produto: gerar variantes ao acrescentar valor/opção | estado | +"GG" → linhas NOVA para cada combinação; +opção → pede o valor das existentes | front (S6) |
| T69 | CA11, CA10, CA08 | modal de produto: 409 e 400 | erro | 409 → Aviso de erro no topo, modal aberto; 400 → mensagem; 200 → fecha, recarrega lista e painel | front (S6) |
| T70 | CA12 | painel Ajustar estoque | estado | sem mudança → Salvar desabilitado; muda 2 → "Variantes alteradas 2"; envia só as alteradas; 409 → Aviso, recarrega valores, continua em edição; 200 → sai da edição | front (S6) |
| T71 | CA13, CA14 | catálogo: abas, filtro de categoria, busca e paginação | partição | troca de aba ou filtro volta à página 1 e manda os parâmetros; selos por situação | front (S6) |
| T72 | CA13 | Configurações: gravar o limite | erro | 200 → valor salvo; 400 → mensagem no campo | front (S6) |
| T73 | CA16 | painel do pedido e do atendimento mostram "Indisponível" | partição | item com `disponivel` falso → selo no `CartItem` | front (S6) |
| T74 | RN19 | menu com Produtos, Categorias e Configurações | partição | clicar em cada NavItem → página correspondente montada | front (S6) |
| T75 | CA15, RN16 | remoção do indisponível sobrevive à recusa do finalizar | estado | carrinho com item inativo → finalizar recusado; depois do rollback-ou-não, o item não está mais no carrinho no banco e o estoque voltou | integração (S3) |

## Casos de borda e erros
- **Vazio:** catálogo sem produtos mostra a lista vazia com total 0; categorias sem nenhuma mostra só o cabeçalho; ajuste com lista vazia = 400 (o front desabilita Salvar).
- **Nulo:** categoria nula no produto; descrição nula (vazia vira nula); SKU vazio vira nulo (não conta para unicidade).
- **Limites:** nomes, descrições, preço, estoque, número de opções, valores e variantes conforme RN01–RN11; limite de estoque baixo 0 e 9.999.
- **Concorrência:** carrinho x edição/ajuste de estoque (RN09/RN11, D05, D06); dois atendentes no mesmo produto (RN10); duas categorias com o mesmo nome ao mesmo tempo (índice único, T11); apagar a categoria enquanto um produto é salvo com ela (FK `ON DELETE SET NULL`: o produto fica sem categoria, ou o salvamento recebe 400 se a categoria sumiu antes da checagem).
- **Item desativado depois de entrar no carrinho ou no pedido:** RN15–RN17. Cancelar um pedido devolve o estoque mesmo de variante inativa (`devolverEstoque` não filtra `ativo`).
- **Permissão:** não há login; isolamento por empresa via `EmpresaAtual` (RN19).
- **Excluir em massa:** excluir um valor com várias variantes, uma delas já vendida → recusa tudo (RN08), com o nome da primeira encontrada.

## Impacto
- **Banco:** migration nova com `categoria` (`id`, `empresa_id`, `nome`, `nome_normalizado`, `descricao`, `criado_em`, `atualizado_em`; `UNIQUE (empresa_id, nome_normalizado)`; `UNIQUE (empresa_id, id)` para a FK composta), `produto.categoria_id` (FK composta `(empresa_id, categoria_id)` com `ON DELETE SET NULL (categoria_id)`), `produto.versao int NOT NULL DEFAULT 0`, backfill e remoção de `produto.categoria`; outra migration com `empresa_configuracao` (`empresa_id` PK/FK, `limite_estoque_baixo int NOT NULL DEFAULT 3 CHECK (0..9999)`) e a linha de cada empresa existente. RLS ligada nas duas tabelas. Versões reservadas no `/to-tickets` (a maior hoje é V10). Índice único de SKU por empresa: o SKU vive em `variante`, que não tem `empresa_id`; a unicidade é garantida pelo serviço com a checagem dentro da transação (T26), sem índice.
- **APIs públicas:** novas `/api/categorias`, `/api/produtos`, `/api/empresa/configuracao`. Alteradas (campo novo, compatível): `GET /api/carrinhos` e `GET /api/pedidos/{id}` ganham `disponivel` por item, e o total do carrinho deixa de somar indisponíveis; `POST /api/pedidos/{id}/validar` ganha um 409 novo.
- **Módulos:** `produto` passa a depender de `empresa` (D16; `package-info` e a tabela do CLAUDE.md). O `ModulosTest` regenera o diagrama.
- **IA:** DTO da tool de carrinho e o `sistema-atendimento.txt` (regra do item indisponível); conferir com `scripts/avaliacao/` (manual).
- **Front:** três telas novas no `App.tsx` (Produtos, Categorias, Configurações), componentes e hooks novos; `CartItem` ganha o selo. Tokens só de `tokens.css`.
- **Dados existentes:** os produtos do seed passam a ter categorias "Camisa", "Calça"… (texto com inicial maiúscula); a busca do bot continua achando pelos mesmos termos.
- **Docs:** `docs/contexto.md` tira "produtos" de "Fora do escopo por enquanto"; `GLOSSARY.md` já tem a seção Catálogo (grill); CLAUDE.md (estrutura dos módulos `produto`, `empresa`, `carrinho`, `pedido` e do front) atualizado pelos tickets.
- **Performance:** o catálogo da gestão roda em Java sobre os produtos da empresa (como a busca do bot, D10 da spec do catálogo), aceitável para o tamanho atual; paginação no serviço.

## Perguntas em aberto
