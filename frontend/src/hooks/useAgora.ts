import { useEffect, useState } from 'react'

/** `Date.now()` atualizado a cada `intervaloMs`, para o tempo relativo dos cards andar sozinho. */
export function useAgora(intervaloMs = 60_000): number {
  const [agora, setAgora] = useState(() => Date.now())

  useEffect(() => {
    const id = setInterval(() => setAgora(Date.now()), intervaloMs)
    return () => clearInterval(id)
  }, [intervaloMs])

  return agora
}
