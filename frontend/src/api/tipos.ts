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

export type ItemCarrinho = {
  varianteId: string
  nome: string
  precoUnitario: number
  quantidade: number
  subtotal: number
}

export type CarrinhoDoCliente = {
  clienteId: string
  quantidadeItens: number
  total: number
  itens: ItemCarrinho[]
}

export type StatusPedido =
  | 'AGUARDANDO_VALIDACAO'
  | 'AGUARDANDO_PAGAMENTO'
  | 'CONCLUIDO'
  | 'CANCELADO'

export type PedidoResumo = {
  id: string
  numero: number
  status: StatusPedido
  formaEntrega: string
  formaPagamento: string
}

export type MotivoChamado = 'PEDIDO_FINALIZADO' | 'CLIENTE_PEDIU' | 'FALHA_TECNICA'
