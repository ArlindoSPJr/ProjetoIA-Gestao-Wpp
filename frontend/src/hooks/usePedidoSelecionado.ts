import { ErroApi, buscarPedido } from '../api/api'
import type { PedidoResposta } from '../api/tipos'
import { useSecao } from './useSecao'

// `null` = o pedido não existe (404); os outros erros sobem como falha.
async function buscarOuNulo(id: string): Promise<PedidoResposta | null> {
  try {
    return await buscarPedido(id)
  } catch (falha) {
    if (falha instanceof ErroApi && falha.status === 404) {
      return null
    }
    throw falha
  }
}

/**
 * O detalhe do pedido selecionado (`GET /api/pedidos/{id}`). Trocar o id descarta a resposta atrasada do anterior;
 * 404 chama `aoNaoEncontrado` (o pedido sumiu) sem marcar erro; outra falha marca `erro` na seção.
 * `substituir` põe o corpo de uma ação no lugar do detalhe, sem GET.
 */
export function usePedidoSelecionado(id: string | null, aoNaoEncontrado: () => void) {
  const {
    secao: pedido,
    recarregar,
    substituir: substituirNaSecao,
  } = useSecao(id, () => buscarOuNulo(id as string), aoNaoEncontrado)
  // o corpo de uma ação vale como o detalhe, desde que o pedido dele ainda seja o selecionado
  const substituir = (novo: PedidoResposta) => substituirNaSecao(novo.id, novo)
  return { pedido, recarregar, substituir }
}
