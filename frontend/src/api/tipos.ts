export type EstadoConversa = 'BOT' | 'AGUARDANDO_HUMANO' | 'HUMANO'

export type AutorMensagem = 'CLIENTE' | 'BOT' | 'ATENDENTE'

export type UltimaMensagem = {
  texto: string
  autor: AutorMensagem
  criadoEm: string
}

export type Conversa = {
  conversaId: string
  estado: EstadoConversa
  clienteId: string
  nome: string
  telefone: string
  ultimaMensagem: UltimaMensagem | null
  pedidoId: string | null
}

export type QuadroResposta = {
  aguardandoHumano: Conversa[]
  humano: Conversa[]
  bot: Conversa[]
}

export type MotivoChamado = 'PEDIDO_FINALIZADO' | 'CLIENTE_PEDIU' | 'FALHA_TECNICA'

export type StatusPedido =
  | 'AGUARDANDO_VALIDACAO'
  | 'AGUARDANDO_PAGAMENTO'
  | 'CONCLUIDO'
  | 'CANCELADO'

// Só o que o card do quadro não tem: o chamado mais recente (motivos vazios e data nula sem chamado).
export type ConversaDetalhe = {
  conversaId: string
  estado: EstadoConversa
  pedidoId: string | null
  motivos: MotivoChamado[]
  chamadoCriadoEm: string | null
}

export type ItemCarrinho = {
  varianteId: string
  nome: string
  precoUnitario: number
  quantidade: number
  subtotal: number
  // Falso quando a variante saiu de venda: o item fica listado, fora do total (até o pedido ser validado).
  disponivel: boolean
}

export type ItemPedido = ItemCarrinho

// Mesmos campos do `Endereco` do backend; só o complemento é opcional.
export type EnderecoPedido = {
  cep: string
  logradouro: string
  numero: string
  complemento: string | null
  bairro: string
  cidade: string
  uf: string
}

// O detalhe do pedido (`PedidoDetalhe` do backend): o painel de Atendimentos usa só o começo, o da aba Pedidos usa tudo.
// `frete` é nulo até o pedido ser validado; `total` é o gravado, senão a soma dos itens.
export type PedidoResposta = {
  id: string
  numero: number
  status: StatusPedido
  formaEntrega: string
  formaPagamento: string
  exigeEndereco: boolean
  endereco: EnderecoPedido | null
  cliente: string
  criadoEm: string
  itens: ItemPedido[]
  quantidadeItens: number
  subtotalItens: number
  frete: number | null
  total: number
}

// Uma linha da tabela de pedidos.
export type PedidoNaLista = {
  id: string
  numero: number
  cliente: string
  quantidadeItens: number
  total: number
  status: StatusPedido
  criadoEm: string
}

export type PaginaPedidos = {
  pedidos: PedidoNaLista[]
  pagina: number
  totalPedidos: number
}

export type CarrinhoResposta = {
  clienteId: string
  quantidadeItens: number
  total: number
  itens: ItemCarrinho[]
}

// `CategoriaResumo` do backend: `quantidadeProdutos` conta produtos ativos e inativos.
export type Categoria = {
  id: string
  nome: string
  descricao: string | null
  quantidadeProdutos: number
}

// O que o modal envia ao criar e ao editar (descrição vazia vira nula no backend).
export type DadosCategoria = { nome: string; descricao: string }

// `ConfiguracaoEmpresa` do backend: unidades por variante a partir das quais o catálogo avisa "estoque baixo" (0 desliga).
export type ConfiguracaoEmpresa = { limiteEstoqueBaixo: number }

// `SituacaoProduto` do backend (RN13).
export type SituacaoProduto = 'INATIVO' | 'ESGOTADO' | 'ESTOQUE_BAIXO' | 'EM_ESTOQUE'

// `ProdutoNaLista`: preço nulo sem variante ativa; mínimo e máximo iguais quando o preço é um só.
export type ProdutoNaLista = {
  id: string
  nome: string
  categoria: string | null
  opcoes: string[]
  variantesAtivas: number
  unidades: number
  precoMinimo: number | null
  precoMaximo: number | null
  situacao: SituacaoProduto
}

export type PaginaProdutos = {
  produtos: ProdutoNaLista[]
  pagina: number
  totalProdutos: number
}

export type OpcaoProduto = { id: string; nome: string; valores: { id: string; valor: string }[] }

// `VarianteDetalhe`: `nome` já junta os valores ("Preta · M"); `estoqueBaixo` só vale para variante ativa.
export type VarianteProduto = {
  id: string
  sku: string | null
  nome: string
  valorIds: string[]
  preco: number
  estoque: number
  ativo: boolean
  estoqueBaixo: boolean
}

export type ProdutoDetalhe = {
  id: string
  nome: string
  descricao: string | null
  categoriaId: string | null
  categoria: string | null
  ativo: boolean
  versao: number
  situacao: SituacaoProduto
  unidades: number
  precoMinimo: number | null
  precoMaximo: number | null
  opcoes: OpcaoProduto[]
  variantes: VarianteProduto[]
}

// Um ajuste de estoque: o valor que o painel mostrava e o que o atendente digitou.
export type AjusteEstoque = { varianteId: string; estoqueAnterior: number; estoqueNovo: number }

// Categoria do filtro: todas, só as sem categoria (`sem`) ou o id de uma.
export type FiltroCategoria = 'todas' | 'sem' | string

export type FiltroProdutos = {
  busca: string
  categoria: FiltroCategoria
  situacao: Extract<SituacaoProduto, 'ESTOQUE_BAIXO' | 'ESGOTADO'> | null
}

// Uma variante do POST /api/produtos: `valores` traz o texto do valor de cada opção, na ordem das opções. Preço e estoque
// nulos quando o texto digitado não é número: o backend recusa com 400 e a mensagem dele aparece no modal.
export type DadosVariante = {
  sku: string
  preco: number | null
  estoque: number | null
  ativo: boolean
  valores: string[]
}

// O corpo do POST /api/produtos (RN03 a RN06).
export type DadosProduto = {
  nome: string
  descricao: string
  categoriaId: string | null
  ativo: boolean
  opcoes: { nome: string; valores: string[] }[]
  variantes: DadosVariante[]
}

// O corpo do PUT /api/produtos/{id} (RN07 a RN10): `versao` e o estoque anterior vêm do que o modal viu ao abrir; `id`
// nulo é o que é novo.
export type DadosEdicao = {
  versao: number
  nome: string
  descricao: string
  categoriaId: string | null
  ativo: boolean
  opcoes: { id: string | null; nome: string; valores: { id: string | null; valor: string }[] }[]
  variantes: (DadosVariante & { id: string | null; estoqueAnterior: number | null })[]
}
