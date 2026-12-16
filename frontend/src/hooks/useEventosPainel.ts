import { useEffect, useRef } from 'react'

const URL_EVENTOS = '/api/conversas/eventos'

/** Espera antes de recriar uma conexão que o navegador fechou de vez (ex.: backend reiniciando). */
export const ATRASO_REABERTURA_MS = 3000

// O backend envia eventos nomeados (SseEmitter.event().name(tipo)); `onmessage` só pega os sem nome.
// Mantenha em sincronia com `TipoEventoAtendimento` (backend): tipo novo fora desta lista não recarrega a tela.
const EVENTOS_NOMEADOS = ['CHAMADO_ABERTO', 'CHAMADO_ATUALIZADO', 'NOVA_MENSAGEM', 'CONVERSA_ASSUMIDA', 'message']

type Callbacks = { aoEvento: () => void; aoReconectar: () => void }

/**
 * Mantém a conexão SSE do painel. Qualquer evento chama `aoEvento`; o `open` que segue uma
 * queda (`error`) chama `aoReconectar`, porque eventos perdidos na queda só voltam pela recarga.
 * Se o navegador desiste da conexão (`readyState` CLOSED), recria o `EventSource` após o atraso.
 * Os callbacks ficam em ref: trocar de função não reabre a conexão.
 */
export function useEventosPainel({ aoEvento, aoReconectar }: Callbacks): void {
  const callbacks = useRef<Callbacks>({ aoEvento, aoReconectar })

  useEffect(() => {
    callbacks.current = { aoEvento, aoReconectar }
  })

  useEffect(() => {
    let caiu = false
    let temporizador: ReturnType<typeof setTimeout> | undefined

    function abrir(): EventSource {
      const nova = new EventSource(URL_EVENTOS)
      EVENTOS_NOMEADOS.forEach((tipo) =>
        nova.addEventListener(tipo, () => callbacks.current.aoEvento()),
      )
      nova.addEventListener('error', () => {
        caiu = true
        // CLOSED: o servidor respondeu não-200 e o navegador desiste; só recriando a conexão.
        if (nova.readyState === EventSource.CLOSED) {
          nova.close()
          temporizador = setTimeout(() => {
            fonte = abrir()
          }, ATRASO_REABERTURA_MS)
        }
      })
      nova.addEventListener('open', () => {
        if (caiu) {
          caiu = false
          callbacks.current.aoReconectar()
        }
      })
      return nova
    }

    let fonte: EventSource = abrir()

    return () => {
      clearTimeout(temporizador)
      fonte.close()
    }
  }, [])
}
