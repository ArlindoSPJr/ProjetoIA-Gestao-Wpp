import type { CarrinhoDoCliente, PedidoResumo, QuadroResposta } from './tipos'

export class ErroApi extends Error {
  readonly status: number

  constructor(status: number) {
    super(`Resposta ${status} da API`)
    this.name = 'ErroApi'
    this.status = status
  }
}

async function obter<T>(url: string): Promise<T> {
  const resposta = await fetch(url)
  if (!resposta.ok) {
    throw new ErroApi(resposta.status)
  }
  return (await resposta.json()) as T
}

function consulta(chave: string, valores: string[]): string {
  return valores.map((valor) => `${chave}=${encodeURIComponent(valor)}`).join('&')
}

export function buscarConversas(): Promise<QuadroResposta> {
  return obter<QuadroResposta>('/api/conversas')
}

export function buscarCarrinhos(clienteIds: string[]): Promise<CarrinhoDoCliente[]> {
  return obter<CarrinhoDoCliente[]>(`/api/carrinhos?${consulta('clienteId', clienteIds)}`)
}

export function buscarPedidos(ids: string[]): Promise<PedidoResumo[]> {
  return obter<PedidoResumo[]>(`/api/pedidos?${consulta('id', ids)}`)
}
