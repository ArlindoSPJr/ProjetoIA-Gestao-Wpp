import { useCallback, useEffect, useRef, useState } from 'react'
import { ErroApi, assumir as assumirNaApi } from '../api/api'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'

type Opcoes = {
  conversaId: string | null
  aposAssumir: () => void
  aoNaoEncontrada: () => void
}

// O aviso guarda a conversa que o gerou: com outra conversa selecionada, ele não vale.
type Aviso = { conversaId: string; texto: string }

type Resultado = 'assumida' | 'naoEncontrada' | { aviso: string; recarregar: boolean }

async function postar(conversaId: string): Promise<Resultado> {
  try {
    await assumirNaApi(conversaId)
    return 'assumida'
  } catch (falha) {
    if (falha instanceof ErroApi && falha.status === 409) {
      return { aviso: falha.erro ?? MENSAGEM_FALHA_CARGA, recarregar: true }
    }
    if (falha instanceof ErroApi && falha.status === 404) {
      return 'naoEncontrada'
    }
    return { aviso: MENSAGEM_FALHA_CARGA, recarregar: false }
  }
}

/**
 * `POST /api/conversas/{id}/assumir`. 204 e 409 recarregam (`aposAssumir`; no 409 o erro do corpo
 * vira `aviso`); 404 chama `aoNaoEncontrada` (a conversa sumiu); qualquer outra falha mostra a
 * mensagem genérica, sem callback. Um POST em andamento bloqueia o seguinte.
 */
export function useAssumir({ conversaId, aposAssumir, aoNaoEncontrada }: Opcoes) {
  const [aviso, definirAviso] = useState<Aviso | null>(null)
  const emAndamento = useRef(false)
  const callbacks = useRef({ aposAssumir, aoNaoEncontrada })

  useEffect(() => {
    callbacks.current = { aposAssumir, aoNaoEncontrada }
  })

  const assumir = useCallback(async () => {
    if (conversaId === null || emAndamento.current) {
      return
    }
    emAndamento.current = true
    definirAviso(null)
    try {
      const resultado = await postar(conversaId)
      if (resultado === 'naoEncontrada') {
        callbacks.current.aoNaoEncontrada()
      } else if (resultado === 'assumida') {
        callbacks.current.aposAssumir()
      } else {
        definirAviso({ conversaId, texto: resultado.aviso })
        if (resultado.recarregar) {
          callbacks.current.aposAssumir()
        }
      }
    } finally {
      emAndamento.current = false
    }
  }, [conversaId])

  return {
    assumir,
    aviso: aviso !== null && aviso.conversaId === conversaId ? aviso.texto : null,
  }
}
