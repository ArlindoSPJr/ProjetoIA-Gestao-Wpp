import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { buscarConversas } from '../api/api'
import type { QuadroResposta } from '../api/tipos'

// `otimista`: conversa que a tela já mostra em HUMANO enquanto o servidor ainda não confirmou.
type Estado = { quadro: QuadroResposta | null; erro: boolean; otimista: string | null }

type Controle = {
  // a carga em andamento (com a pendente, se houver); nula quando nada está carregando
  emAndamento: { current: Promise<void> | null }
  pendente: { current: boolean }
  definir: Dispatch<SetStateAction<Estado>>
}

function aindaAguarda(quadro: QuadroResposta, conversaId: string | null): boolean {
  return quadro.aguardandoHumano.some((cartao) => cartao.conversaId === conversaId)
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
      otimista: aindaAguarda(quadro, anterior.otimista) ? anterior.otimista : null,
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
 * `assumirLocal` mostra a conversa em HUMANO, no topo, antes de o servidor responder; `desfazerAssumir`
 * a devolve. A mudança local sobrevive a uma carga que ainda traga a conversa aguardando e some quando
 * o servidor já a mostra em outra coluna.
 */
export function useQuadro() {
  const [estado, definir] = useState<Estado>({ quadro: null, erro: false, otimista: null })
  const emAndamento = useRef<Promise<void> | null>(null)
  const pendente = useRef(false)

  const recarregar = useCallback(() => pedirCarga({ emAndamento, pendente, definir }), [])

  useEffect(() => {
    void pedirCarga({ emAndamento, pendente, definir })
  }, [])

  const assumirLocal = useCallback(
    (conversaId: string) => definir((anterior) => ({ ...anterior, otimista: conversaId })),
    [],
  )
  const desfazerAssumir = useCallback(() => definir((anterior) => ({ ...anterior, otimista: null })), [])

  const quadro = useMemo(
    () =>
      estado.quadro !== null && estado.otimista !== null
        ? moverParaHumano(estado.quadro, estado.otimista)
        : estado.quadro,
    [estado.quadro, estado.otimista],
  )

  return { quadro, erro: estado.erro, recarregar, assumirLocal, desfazerAssumir }
}
