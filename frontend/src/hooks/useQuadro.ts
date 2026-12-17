import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { buscarConversas } from '../api/api'
import type { QuadroResposta } from '../api/tipos'

// `otimistas`: conversas que a tela já mostra em HUMANO enquanto o servidor ainda não confirmou.
type Estado = { quadro: QuadroResposta | null; erro: boolean; otimistas: string[] }

type Controle = {
  // a carga em andamento (com a pendente, se houver); nula quando nada está carregando
  emAndamento: { current: Promise<void> | null }
  pendente: { current: boolean }
  definir: Dispatch<SetStateAction<Estado>>
}

function aindaAguardam(quadro: QuadroResposta, conversaIds: string[]): string[] {
  return conversaIds.filter((id) => quadro.aguardandoHumano.some((cartao) => cartao.conversaId === id))
}

function moverParaHumano(quadro: QuadroResposta, conversaId: string): QuadroResposta {
  const cartao = quadro.aguardandoHumano.find((c) => c.conversaId === conversaId)
  if (cartao === undefined) {
    return quadro
  }
  return {
    ...quadro,
    aguardandoHumano: quadro.aguardandoHumano.filter((c) => c !== cartao),
    humano: [{ ...cartao, estado: 'HUMANO' }, ...quadro.humano],
  }
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function carregar(definir: Controle['definir']): Promise<void> {
  try {
    const quadro = await buscarConversas()
    // a mudança local só vale enquanto o servidor ainda mostra a conversa aguardando
    definir((anterior) => ({
      quadro,
      erro: false,
      otimistas: aindaAguardam(quadro, anterior.otimistas),
    }))
  } catch {
    definir((anterior) => ({ ...anterior, erro: true }))
  }
}

async function executar({ emAndamento, pendente, definir }: Controle): Promise<void> {
  try {
    do {
      pendente.current = false
      await carregar(definir)
    } while (pendente.current)
  } finally {
    emAndamento.current = null
  }
}

// Uma carga por vez: pedidos que chegam durante ela viram uma só carga depois dela.
function pedirCarga(controle: Controle): Promise<void> {
  if (controle.emAndamento.current !== null) {
    controle.pendente.current = true
    return controle.emAndamento.current
  }
  controle.emAndamento.current = executar(controle)
  return controle.emAndamento.current
}

/**
 * Conversas do quadro, só o `GET /api/conversas` (pedido e carrinho vêm no detalhe); falha mantém o
 * último quadro. Nunca há duas cargas ao mesmo tempo: `recarregar` durante uma carga agenda uma
 * única carga para depois dela, mesmo que seja chamado várias vezes.
 *
 * `assumirLocal` mostra a conversa em HUMANO, no topo, antes de o servidor responder (pode haver várias
 * ao mesmo tempo); `desfazerAssumir(id)` devolve só aquela. A mudança local sobrevive a uma carga que
 * ainda traga a conversa aguardando e some quando o servidor já a mostra em outra coluna.
 */
export function useQuadro() {
  const [estado, definir] = useState<Estado>({ quadro: null, erro: false, otimistas: [] })
  const emAndamento = useRef<Promise<void> | null>(null)
  const pendente = useRef(false)

  const recarregar = useCallback(() => pedirCarga({ emAndamento, pendente, definir }), [])

  useEffect(() => {
    void pedirCarga({ emAndamento, pendente, definir })
  }, [])

  const assumirLocal = useCallback(
    (conversaId: string) =>
      definir((anterior) => ({ ...anterior, otimistas: [...anterior.otimistas, conversaId] })),
    [],
  )
  const desfazerAssumir = useCallback(
    (conversaId: string) =>
      definir((anterior) => ({ ...anterior, otimistas: anterior.otimistas.filter((id) => id !== conversaId) })),
    [],
  )

  const quadro = useMemo(
    () =>
      estado.quadro === null
        ? null
        : estado.otimistas.reduce(moverParaHumano, estado.quadro),
    [estado.quadro, estado.otimistas],
  )

  return { quadro, erro: estado.erro, recarregar, assumirLocal, desfazerAssumir }
}
