import { useEffect, useRef } from 'react'

const URL_EVENTOS = '/api/conversas/eventos'

// O backend envia eventos nomeados (SseEmitter.event().name(tipo)); `onmessage` só pega os sem nome.
const EVENTOS_NOMEADOS = ['CHAMADO_ABERTO', 'CHAMADO_ATUALIZADO', 'NOVA_MENSAGEM', 'CONVERSA_ASSUMIDA', 'message']

type Callbacks = { aoEvento: () => void; aoReconectar: () => void }

/**
 * Mantém a conexão SSE do painel. Qualquer evento chama `aoEvento`; o `open` que segue uma
 * queda (`error`) chama `aoReconectar`, porque eventos perdidos na queda só voltam pela recarga.
 * Os callbacks ficam em ref: trocar de função não reabre a conexão.
 */
export function useEventosPainel({ aoEvento, aoReconectar }: Callbacks): void {
  const callbacks = useRef<Callbacks>({ aoEvento, aoReconectar })

  useEffect(() => {
    callbacks.current = { aoEvento, aoReconectar }
  })

  useEffect(() => {
    const fonte = new EventSource(URL_EVENTOS)
    let caiu = false

    EVENTOS_NOMEADOS.forEach((tipo) =>
      fonte.addEventListener(tipo, () => callbacks.current.aoEvento()),
    )
    fonte.addEventListener('error', () => {
      caiu = true
    })
    fonte.addEventListener('open', () => {
      if (caiu) {
        caiu = false
        callbacks.current.aoReconectar()
      }
    })

    return () => fonte.close()
  }, [])
}
