import { useCallback, useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'

/** Uma seção do painel: sem dados e sem erro, ainda carrega; com erro e sem dados, falhou. */
export type Secao<T> = { dados: T | null; erro: boolean }

// O resultado guarda a chave que o gerou: com outra chave, ele não vale.
type Estado<T> = { chave: string | null; dados: T | null; erro: boolean }

// `null` = o recurso não existe (404); os outros erros sobem como falha.
type Busca<T> = () => Promise<T | null>

type Ultimo<T> = { buscar: Busca<T>; aoNulo: () => void }

type Controle<T> = {
  sequencia: { current: number }
  definir: Dispatch<SetStateAction<Estado<T>>>
  ultimo: { current: Ultimo<T> }
}

// Fora do componente: o setState só roda depois de um await, nunca no corpo de um efeito.
async function atualizar<T>(chave: string, { sequencia, definir, ultimo }: Controle<T>): Promise<void> {
  sequencia.current += 1
  const minha = sequencia.current
  const vigente = () => minha === sequencia.current
  try {
    const dados = await ultimo.current.buscar()
    if (!vigente()) {
      return
    }
    if (dados === null) {
      ultimo.current.aoNulo()
    } else {
      definir({ chave, dados, erro: false })
    }
  } catch {
    if (vigente()) {
      definir((anterior) =>
        anterior.chave === chave ? { ...anterior, erro: true } : { chave, dados: null, erro: true },
      )
    }
  }
}

// Uma seção que carrega sozinha: a chave identifica o que ela mostra (outra chave = outra busca, e a
// resposta atrasada da anterior é descartada). Falha mantém os últimos dados da mesma chave.
export function useSecao<T>(chave: string | null, buscar: Busca<T>, aoNulo: () => void) {
  const [estado, definir] = useState<Estado<T>>({ chave: null, dados: null, erro: false })
  const sequencia = useRef(0)
  const ultimo = useRef<Ultimo<T>>({ buscar, aoNulo })
  const chaveAtual = useRef(chave)

  useEffect(() => {
    ultimo.current = { buscar, aoNulo }
    chaveAtual.current = chave
  })

  const recarregar = useCallback(async () => {
    if (chave !== null) {
      await atualizar(chave, { sequencia, definir, ultimo })
    }
  }, [chave])

  // Troca os dados por um resultado que já veio de outro lugar (ex.: a resposta de um POST), sem nova busca.
  // Só vale se a chave ainda é a atual; uma busca em andamento deixa de valer.
  const substituir = useCallback((chaveAlvo: string, dados: T) => {
    if (chaveAtual.current === chaveAlvo) {
      sequencia.current += 1
      definir({ chave: chaveAlvo, dados, erro: false })
    }
  }, [])

  useEffect(() => {
    if (chave !== null) {
      void atualizar(chave, { sequencia, definir, ultimo })
    }
    // Chave mudou ou desmontou: invalida a carga em andamento.
    return () => {
      sequencia.current += 1
    }
  }, [chave])

  const daChave = chave !== null && estado.chave === chave
  const secao: Secao<T> = { dados: daChave ? estado.dados : null, erro: daChave && estado.erro }
  return { secao, recarregar, substituir }
}
