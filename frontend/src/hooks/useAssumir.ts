import { useCallback, useEffect, useRef, useState } from 'react'
import { ErroApi, assumir as assumirNaApi } from '../api/api'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'

type Opcoes = {
  conversaId: string | null
  aplicar: (conversaId: string) => void
  desfazer: (conversaId: string) => void
  aposConflito: () => void
  aoNaoEncontrada: (conversaId: string) => void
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
 * `POST /api/conversas/{id}/assumir`, otimista: `aplicar` roda no clique, antes do servidor responder.
 * 204 não faz mais nada (o evento SSE recarrega o quadro). Qualquer falha chama `desfazer`; no 409 o
 * erro do corpo vira `aviso` e `aposConflito` recarrega; no 404 `aoNaoEncontrada` (a conversa sumiu);
 * outra falha só mostra a mensagem genérica. Um POST em andamento bloqueia o seguinte.
 */
export function useAssumir({ conversaId, aplicar, desfazer, aposConflito, aoNaoEncontrada }: Opcoes) {
  const [aviso, definirAviso] = useState<Aviso | null>(null)
  const emAndamento = useRef(false)
  const callbacks = useRef({ aplicar, desfazer, aposConflito, aoNaoEncontrada })

  useEffect(() => {
    callbacks.current = { aplicar, desfazer, aposConflito, aoNaoEncontrada }
  })

  const assumir = useCallback(async () => {
    if (conversaId === null || emAndamento.current) {
      return
    }
    emAndamento.current = true
    definirAviso(null)
    callbacks.current.aplicar(conversaId)
    try {
      const resultado = await postar(conversaId)
      if (resultado === 'assumida') {
        return
      }
      callbacks.current.desfazer(conversaId)
      if (resultado === 'naoEncontrada') {
        callbacks.current.aoNaoEncontrada(conversaId)
        return
      }
      definirAviso({ conversaId, texto: resultado.aviso })
      if (resultado.recarregar) {
        callbacks.current.aposConflito()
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
