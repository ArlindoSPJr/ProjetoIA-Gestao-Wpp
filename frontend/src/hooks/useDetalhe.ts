import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { ErroApi, buscarCarrinho, buscarConversa, buscarPedido } from '../api/api'
import type { CarrinhoResposta, Conversa, ConversaDetalhe, PedidoResposta } from '../api/tipos'

export type Complemento =
  | { tipo: 'pedido'; pedido: PedidoResposta }
  | { tipo: 'carrinho'; carrinho: CarrinhoResposta }

/** Uma seção do painel: sem dados e sem erro, ainda carrega; com erro e sem dados, falhou. */
export type Secao<T> = { dados: T | null; erro: boolean }

// O resultado guarda a chave que o gerou: com outra chave, ele não vale.
type Estado<T> = { chave: string | null; dados: T | null; erro: boolean }

// `null` = a conversa não existe (404); os outros erros sobem como falha.
type Busca<T> = () => Promise<T | null>

type Ultimo<T> = { buscar: Busca<T>; aoNulo: () => void }

type Controle<T> = {
  sequencia: { current: number }
  definir: Dispatch<SetStateAction<Estado<T>>>
  ultimo: { current: Ultimo<T> }
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function atualizar<T>(chave: string, { sequencia, definir, ultimo }: Controle<T>): Promise<void> {
  sequencia.current += 1
  const minha = sequencia.current
  const vigente = () => minha === sequencia.current
  try {
    const dados = await ultimo.current.buscar()
    if (!vigente()) {
      return
    }
    if (dados === null) {
      ultimo.current.aoNulo()
    } else {
      definir({ chave, dados, erro: false })
    }
  } catch {
    if (vigente()) {
      definir((anterior) =>
        anterior.chave === chave ? { ...anterior, erro: true } : { chave, dados: null, erro: true },
      )
    }
  }
}

// Uma seção que carrega sozinha: a chave identifica o que ela mostra (outra chave = outra busca, e a
// resposta atrasada da anterior é descartada). Falha mantém os últimos dados da mesma chave.
function useSecao<T>(chave: string | null, buscar: Busca<T>, aoNulo: () => void) {
  const [estado, definir] = useState<Estado<T>>({ chave: null, dados: null, erro: false })
  const sequencia = useRef(0)
  const ultimo = useRef<Ultimo<T>>({ buscar, aoNulo })

  useEffect(() => {
    ultimo.current = { buscar, aoNulo }
  })

  const recarregar = useCallback(async () => {
    if (chave !== null) {
      await atualizar(chave, { sequencia, definir, ultimo })
    }
  }, [chave])

  useEffect(() => {
    if (chave !== null) {
      void atualizar(chave, { sequencia, definir, ultimo })
    }
    // Chave mudou ou desmontou: invalida a carga em andamento.
    return () => {
      sequencia.current += 1
    }
  }, [chave])

  const daChave = chave !== null && estado.chave === chave
  const secao: Secao<T> = { dados: daChave ? estado.dados : null, erro: daChave && estado.erro }
  return { secao, recarregar }
}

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
