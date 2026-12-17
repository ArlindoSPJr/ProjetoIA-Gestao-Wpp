import { buscarPedidos } from '../api/api'
import type { StatusPedido } from '../api/tipos'
import { useSecao } from './useSecao'

const NADA = () => {}

/**
 * A página da lista de pedidos para o status (nulo = todos) e a página (a partir de 0). Trocar status ou página
 * é outra busca: a resposta atrasada da anterior é descartada e, sem dados da nova, a lista aparece como carregando.
 * Falha mantém os últimos dados da mesma busca. `recarregar` refaz a busca atual.
 */
export function usePedidos(status: StatusPedido | null, pagina: number) {
  const { secao: lista, recarregar } = useSecao(
    `${status ?? 'TODOS'}:${pagina}`,
    () => buscarPedidos(status, pagina),
    NADA,
  )
  return { lista, recarregar }
}
