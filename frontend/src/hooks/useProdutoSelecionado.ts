import { ErroApi, buscarProduto } from '../api/api'
import type { ProdutoDetalhe } from '../api/tipos'
import { useSecao } from './useSecao'

// `null` = o produto não existe (404); os outros erros sobem como falha.
async function buscarOuNulo(id: string): Promise<ProdutoDetalhe | null> {
  try {
    return await buscarProduto(id)
  } catch (falha) {
    if (falha instanceof ErroApi && falha.status === 404) {
      return null
    }
    throw falha
  }
}

/**
 * O detalhe do produto selecionado (`GET /api/produtos/{id}`). Trocar o id descarta a resposta atrasada do anterior;
 * 404 chama `aoNaoEncontrado` (o produto sumiu) sem marcar erro; outra falha marca `erro` na seção.
 * `substituir` põe o corpo de uma ação no lugar do detalhe, sem GET.
 */
export function useProdutoSelecionado(id: string | null, aoNaoEncontrado: () => void) {
  const {
    secao: produto,
    recarregar,
    substituir: substituirNaSecao,
  } = useSecao(id, () => buscarOuNulo(id as string), aoNaoEncontrado)
  // o corpo de uma ação vale como o detalhe, desde que o produto dele ainda seja o selecionado
  const substituir = (novo: ProdutoDetalhe) => substituirNaSecao(novo.id, novo)
  return { produto, recarregar, substituir }
}
