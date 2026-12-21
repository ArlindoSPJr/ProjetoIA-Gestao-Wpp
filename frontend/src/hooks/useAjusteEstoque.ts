import { useCallback, useEffect, useRef, useState } from 'react'
import { ErroApi, ajustarEstoque } from '../api/api'
import type { AjusteEstoque, ProdutoDetalhe } from '../api/tipos'
import { MENSAGEM_FALHA_AJUSTE_ESTOQUE } from '../dominio/mensagens'

type Opcoes = {
  produtoId: string | null
  aoSucesso: (produto: ProdutoDetalhe) => void
  aoConflito: (produtoId: string) => void
  aoNaoEncontrado: (produtoId: string) => void
}

// O texto guarda o produto que o gerou: com outro produto selecionado, ele não vale.
type Mensagem = { produtoId: string; texto: string }

type Resultado =
  | { tipo: 'sucesso'; produto: ProdutoDetalhe }
  | { tipo: 'naoEncontrado' }
  | { tipo: 'conflito'; texto: string }
  | { tipo: 'falha'; texto: string }

async function enviar(produtoId: string, ajustes: AjusteEstoque[]): Promise<Resultado> {
  try {
    return { tipo: 'sucesso', produto: await ajustarEstoque(produtoId, ajustes) }
  } catch (falha) {
    if (!(falha instanceof ErroApi)) {
      return { tipo: 'falha', texto: MENSAGEM_FALHA_AJUSTE_ESTOQUE }
    }
    const texto = falha.erro ?? MENSAGEM_FALHA_AJUSTE_ESTOQUE
    if (falha.status === 404) {
      return { tipo: 'naoEncontrado' }
    }
    return falha.status === 409 ? { tipo: 'conflito', texto } : { tipo: 'falha', texto }
  }
}

/**
 * `PUT /api/produtos/{id}/estoque` (RN11, tudo ou nada). `executar` devolve se gravou. Sucesso entrega o detalhe novo
 * (`aoSucesso`); 409 mostra o `erro` do corpo e chama `aoConflito` com o id (o painel recarrega os valores atuais e
 * continua em edição); 404 chama `aoNaoEncontrado` (o produto sumiu); 400 e outra falha mostram o `aviso`. Um PUT em
 * andamento bloqueia o seguinte.
 */
export function useAjusteEstoque({ produtoId, aoSucesso, aoConflito, aoNaoEncontrado }: Opcoes) {
  const [aviso, definirAviso] = useState<Mensagem | null>(null)
  const [emAndamento, definirEmAndamento] = useState(false)
  const [produtoDoEstado, definirProdutoDoEstado] = useState(produtoId)
  const bloqueado = useRef(false)
  const callbacks = useRef({ aoSucesso, aoConflito, aoNaoEncontrado })

  // outro produto selecionado: o aviso do anterior não volta se ele for reaberto
  if (produtoDoEstado !== produtoId) {
    definirProdutoDoEstado(produtoId)
    definirAviso(null)
  }

  useEffect(() => {
    callbacks.current = { aoSucesso, aoConflito, aoNaoEncontrado }
  })

  const executar = useCallback(
    async (ajustes: AjusteEstoque[]): Promise<boolean> => {
      if (produtoId === null || bloqueado.current) {
        return false
      }
      bloqueado.current = true
      definirEmAndamento(true)
      definirAviso(null)
      try {
        const resultado = await enviar(produtoId, ajustes)
        switch (resultado.tipo) {
          case 'sucesso':
            callbacks.current.aoSucesso(resultado.produto)
            return true
          case 'naoEncontrado':
            callbacks.current.aoNaoEncontrado(produtoId)
            return false
          case 'conflito':
            definirAviso({ produtoId, texto: resultado.texto })
            callbacks.current.aoConflito(produtoId)
            return false
          case 'falha':
            definirAviso({ produtoId, texto: resultado.texto })
            return false
        }
      } finally {
        bloqueado.current = false
        definirEmAndamento(false)
      }
    },
    [produtoId],
  )

  const limpar = useCallback(() => definirAviso(null), [])
  return { executar, emAndamento, aviso: aviso?.produtoId === produtoId ? aviso.texto : null, limpar }
}
