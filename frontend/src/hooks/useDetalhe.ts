import { useCallback } from 'react'
import { ErroApi, buscarCarrinho, buscarConversa, buscarPedido } from '../api/api'
import type { CarrinhoResposta, Conversa, ConversaDetalhe, PedidoResposta } from '../api/tipos'
import { useSecao } from './useSecao'

export type Complemento =
  | { tipo: 'pedido'; pedido: PedidoResposta }
  | { tipo: 'carrinho'; carrinho: CarrinhoResposta }

async function buscarChamado(conversaId: string): Promise<ConversaDetalhe | null> {
  try {
    return await buscarConversa(conversaId)
  } catch (falha) {
    if (falha instanceof ErroApi && falha.status === 404) {
      return null
    }
    throw falha
  }
}

// O card dita qual complemento buscar (pedido se tem `pedidoId`, senão carrinho), nunca os dois.
async function buscarComplemento(cartao: Conversa): Promise<Complemento> {
  return cartao.pedidoId !== null
    ? { tipo: 'pedido', pedido: await buscarPedido(cartao.pedidoId) }
    : { tipo: 'carrinho', carrinho: await buscarCarrinho(cartao.clienteId) }
}

function chaveDoComplemento(cartao: Conversa | null): string | null {
  if (cartao === null) {
    return null
  }
  return cartao.pedidoId !== null ? `pedido:${cartao.pedidoId}` : `carrinho:${cartao.clienteId}`
}

const NADA = () => {}

/**
 * O que o painel busca do card selecionado, em paralelo e por seção: o chamado (`GET /api/conversas/{id}`) e o
 * pedido (se o card tem `pedidoId`) ou o carrinho do cliente (se não tem), nunca os dois. Nome, telefone e
 * estado vêm do próprio card, sem busca. 404 do chamado chama `aoNaoEncontrada` (a conversa sumiu) sem marcar
 * erro; falha de uma seção não afeta a outra.
 */
export function useDetalhe(cartao: Conversa | null, aoNaoEncontrada: () => void) {
  const conversaId = cartao?.conversaId ?? null
  const { secao: chamado, recarregar: recarregarChamado } = useSecao(
    conversaId,
    () => buscarChamado(conversaId as string),
    aoNaoEncontrada,
  )
  const { secao: complemento, recarregar: recarregarComplemento } = useSecao(
    chaveDoComplemento(cartao),
    () => buscarComplemento(cartao as Conversa),
    NADA,
  )

  const recarregar = useCallback(
    () => Promise.all([recarregarChamado(), recarregarComplemento()]).then(NADA),
    [recarregarChamado, recarregarComplemento],
  )

  return { chamado, complemento, recarregar }
}
