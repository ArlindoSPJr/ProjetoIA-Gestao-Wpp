import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { buscarConversas } from '../api/api'
import type { QuadroResposta } from '../api/tipos'

type Estado = { quadro: QuadroResposta | null; erro: boolean }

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
    const quadro = await buscarConversas()
    if (vigente()) {
      definir({ quadro, erro: false })
    }
  } catch {
    if (vigente()) {
      definir((anterior) => ({ ...anterior, erro: true }))
    }
  }
}

/** Conversas do quadro, só o `GET /api/conversas` (pedido e carrinho vêm no detalhe); falha mantém o último quadro. */
export function useQuadro() {
  const [estado, definir] = useState<Estado>({ quadro: null, erro: false })
  const sequencia = useRef(0)

  const recarregar = useCallback(() => atualizar({ sequencia, definir }), [])

  useEffect(() => {
    void atualizar({ sequencia, definir })
  }, [])

  return { quadro: estado.quadro, erro: estado.erro, recarregar }
}
