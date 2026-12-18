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
