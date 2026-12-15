import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { buscarCarrinhos, buscarConversas, buscarPedidos } from '../api/api'
import type { CarrinhoDoCliente, Conversa, PedidoResumo, QuadroResposta } from '../api/tipos'

export type CartaoConversa = Conversa & { carrinho?: CarrinhoDoCliente; pedido?: PedidoResumo }

export type QuadroCompleto = {
  aguardandoHumano: CartaoConversa[]
  humano: CartaoConversa[]
  bot: CartaoConversa[]
}

type Estado = { quadro: QuadroCompleto | null; erro: boolean }

function juntar(
  base: QuadroResposta,
  carrinhos: CarrinhoDoCliente[],
  pedidos: PedidoResumo[],
): QuadroCompleto {
  const carrinhoDoCliente = new Map(carrinhos.map((c) => [c.clienteId, c]))
  const pedidoPorId = new Map(pedidos.map((p) => [p.id, p]))
  const cartoes = (conversas: Conversa[]): CartaoConversa[] =>
    conversas.map((c) => ({
      ...c,
      carrinho: carrinhoDoCliente.get(c.clienteId),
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
  const clienteIds = [...new Set(conversas.map((c) => c.clienteId))]
  const pedidoIds = [
    ...new Set(conversas.flatMap((c) => (c.pedidoId === null ? [] : [c.pedidoId]))),
  ]
  // uma query sem id daria 400: só busca o que tem o que buscar
  const [carrinhos, pedidos] = await Promise.all([
    clienteIds.length > 0 ? buscarCarrinhos(clienteIds) : [],
    pedidoIds.length > 0 ? buscarPedidos(pedidoIds) : [],
  ])
  return juntar(base, carrinhos, pedidos)
}

type Controle = {
  sequencia: { current: number }
  montado: { current: boolean }
  definir: Dispatch<SetStateAction<Estado>>
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function atualizar({ sequencia, montado, definir }: Controle): Promise<void> {
  sequencia.current += 1
  const minha = sequencia.current
  const vigente = () => montado.current && minha === sequencia.current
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

/** Conversas do quadro com o carrinho e o pedido de cada uma; falha mantém o último quadro. */
export function useQuadro() {
  const [estado, definir] = useState<Estado>({ quadro: null, erro: false })
  const sequencia = useRef(0)
  const montado = useRef(true)

  const recarregar = useCallback(
    () => atualizar({ sequencia, montado, definir }),
    [],
  )

  useEffect(() => {
    montado.current = true
    void atualizar({ sequencia, montado, definir })
    return () => {
      montado.current = false
    }
  }, [])

  return { quadro: estado.quadro, erro: estado.erro, recarregar }
}
