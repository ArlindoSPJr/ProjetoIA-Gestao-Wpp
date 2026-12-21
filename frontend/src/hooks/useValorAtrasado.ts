import { useEffect, useState } from 'react'

/** O valor só muda `espera` ms depois do último que chegou: a busca digitada não vira uma requisição por tecla. */
export function useValorAtrasado<T>(valor: T, espera: number): T {
  const [atrasado, definirAtrasado] = useState(valor)
  useEffect(() => {
    const temporizador = setTimeout(() => definirAtrasado(valor), espera)
    return () => clearTimeout(temporizador)
  }, [valor, espera])
  return atrasado
}
