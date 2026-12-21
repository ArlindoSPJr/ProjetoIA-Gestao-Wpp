import { buscarProdutos } from '../api/api'
import type { FiltroProdutos } from '../api/tipos'
import { useSecao } from './useSecao'

const NADA = () => {}

/**
 * A página do catálogo para o filtro e a página (a partir de 0). Trocar filtro ou página é outra busca: a resposta
 * atrasada da anterior é descartada e, sem dados da nova, a lista aparece como carregando. Falha mantém os últimos
 * dados da mesma busca. `recarregar` refaz a busca atual.
 */
export function useProdutos(filtro: FiltroProdutos, pagina: number) {
  const chave = JSON.stringify([filtro.busca.trim(), filtro.categoria, filtro.situacao, pagina])
  const { secao: lista, recarregar } = useSecao(chave, () => buscarProdutos(filtro, pagina), NADA)
  return { lista, recarregar }
}
