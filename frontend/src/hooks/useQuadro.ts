import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { buscarConversas, buscarPedidos } from '../api/api'
import type { Conversa, PedidoResumo, QuadroResposta } from '../api/tipos'

export type CartaoConversa = Conversa & { pedido?: PedidoResumo }

export type QuadroCompleto = {
  aguardandoHumano: CartaoConversa[]
  humano: CartaoConversa[]
  bot: CartaoConversa[]
}

type Estado = { quadro: QuadroCompleto | null; erro: boolean }

function juntar(base: QuadroResposta, pedidos: PedidoResumo[]): QuadroCompleto {
  const pedidoPorId = new Map(pedidos.map((p) => [p.id, p]))
  const cartoes = (conversas: Conversa[]): CartaoConversa[] =>
    conversas.map((c) => ({
      ...c,
      pedido: c.pedidoId === null ? undefined : pedidoPorId.get(c.pedidoId),
    }))
  return {
    aguardandoHumano: cartoes(base.aguardandoHumano),
    humano: cartoes(base.humano),
    bot: cartoes(base.bot),
  }
}

async function carregar(): Promise<QuadroCompleto> {
  const base = await buscarConversas()
  const conversas = [...base.aguardandoHumano, ...base.humano, ...base.bot]
  const pedidoIds = [
    ...new Set(conversas.flatMap((c) => (c.pedidoId === null ? [] : [c.pedidoId]))),
  ]
  // uma query sem id daria 400: só busca se houver pedidoId
  const pedidos = pedidoIds.length > 0 ? await buscarPedidos(pedidoIds) : []
  return juntar(base, pedidos)
}

type Controle = {
  sequencia: { current: number }
  definir: Dispatch<SetStateAction<Estado>>
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function atualizar({ sequencia, definir }: Controle): Promise<void> {
  sequencia.current += 1
  const minha = sequencia.current
  const vigente = () => minha === sequencia.current
  try {
    const quadro = await carregar()
    if (vigente()) {
      definir({ quadro, erro: false })
    }
  } catch {
    if (vigente()) {
      definir((anterior) => ({ ...anterior, erro: true }))
    }
  }
}

/** Conversas do quadro com o pedido de cada uma (o carrinho só vem no detalhe); falha mantém o último quadro. */
export function useQuadro() {
  const [estado, definir] = useState<Estado>({ quadro: null, erro: false })
  const sequencia = useRef(0)

  const recarregar = useCallback(() => atualizar({ sequencia, definir }), [])

  useEffect(() => {
    void atualizar({ sequencia, definir })
  }, [])

  return { quadro: estado.quadro, erro: estado.erro, recarregar }
}
