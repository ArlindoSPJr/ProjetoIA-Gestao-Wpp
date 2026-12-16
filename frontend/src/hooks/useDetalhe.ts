import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { ErroApi, buscarCarrinho, buscarConversa, buscarPedido } from '../api/api'
import type { CarrinhoResposta, ConversaDetalhe, PedidoResposta } from '../api/tipos'

export type Complemento =
  | { tipo: 'pedido'; pedido: PedidoResposta }
  | { tipo: 'carrinho'; carrinho: CarrinhoResposta }

export type Detalhe = { conversa: ConversaDetalhe; complemento: Complemento }

// O resultado guarda o id que o gerou: com outra conversa selecionada, ele não vale.
type Estado = { conversaId: string | null; detalhe: Detalhe | null; erro: boolean }

type Controle = {
  sequencia: { current: number }
  definir: Dispatch<SetStateAction<Estado>>
  aoNaoEncontrada: { current: () => void }
}

const SEM_ESTADO: Estado = { conversaId: null, detalhe: null, erro: false }

// Conversa e complemento chegam juntos ou não chegam: nada de detalhe pela metade.
// A conversa dita qual complemento buscar (pedido se tem `pedidoId`, senão carrinho), nunca os dois.
// `null` = a conversa não existe (404 só no detalhe da conversa; 404 do pedido é falha comum).
async function buscarDetalhe(id: string): Promise<Detalhe | null> {
  let conversa: ConversaDetalhe
  try {
    conversa = await buscarConversa(id)
  } catch (falha) {
    if (falha instanceof ErroApi && falha.status === 404) {
      return null
    }
    throw falha
  }
  const complemento: Complemento = conversa.pedidoId
    ? { tipo: 'pedido', pedido: await buscarPedido(conversa.pedidoId) }
    : { tipo: 'carrinho', carrinho: await buscarCarrinho(conversa.clienteId) }
  return { conversa, complemento }
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function atualizar(id: string, { sequencia, definir, aoNaoEncontrada }: Controle): Promise<void> {
  sequencia.current += 1
  const minha = sequencia.current
  const vigente = () => minha === sequencia.current
  try {
    const detalhe = await buscarDetalhe(id)
    if (!vigente()) {
      return
    }
    if (detalhe === null) {
      aoNaoEncontrada.current()
    } else {
      definir({ conversaId: id, detalhe, erro: false })
    }
  } catch {
    if (vigente()) {
      definir((anterior) =>
        anterior.conversaId === id
          ? { ...anterior, erro: true }
          : { conversaId: id, detalhe: null, erro: true },
      )
    }
  }
}

/**
 * Detalhe da conversa selecionada: `GET /api/conversas/{id}` mais o pedido (se tem `pedidoId`)
 * ou o carrinho do cliente (se não tem), nunca os dois. Falha mantém o último detalhe da mesma
 * conversa; 404 da conversa chama `aoNaoEncontrada` (ela sumiu do quadro) sem marcar erro.
 */
export function useDetalhe(conversaId: string | null, aoNaoEncontrada: () => void) {
  const [estado, definir] = useState<Estado>(SEM_ESTADO)
  const sequencia = useRef(0)
  const callback = useRef(aoNaoEncontrada)

  useEffect(() => {
    callback.current = aoNaoEncontrada
  })

  const recarregar = useCallback(async () => {
    if (conversaId !== null) {
      await atualizar(conversaId, { sequencia, definir, aoNaoEncontrada: callback })
    }
  }, [conversaId])

  useEffect(() => {
    if (conversaId !== null) {
      void atualizar(conversaId, { sequencia, definir, aoNaoEncontrada: callback })
    }
    // Id mudou ou desmontou: invalida a carga em andamento.
    return () => {
      sequencia.current += 1
    }
  }, [conversaId])

  const doIdAtual = conversaId !== null && estado.conversaId === conversaId
  return {
    detalhe: doIdAtual ? estado.detalhe : null,
    erro: doIdAtual && estado.erro,
    recarregar,
  }
}
