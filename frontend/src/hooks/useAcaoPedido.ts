import { useCallback, useEffect, useRef, useState } from 'react'
import { ErroApi, cancelarPedido, concluirPedido, validarPedido } from '../api/api'
import type { PedidoResposta } from '../api/tipos'
import { MENSAGEM_FALHA_ACAO_PEDIDO } from '../dominio/mensagens'

export type AcaoPedido =
  | { tipo: 'validar'; frete: number | null }
  | { tipo: 'cancelar' }
  | { tipo: 'concluir' }

type Opcoes = {
  pedidoId: string | null
  aoSucesso: (pedido: PedidoResposta) => void
  aoConflito: (pedidoId: string) => void
  aoNaoEncontrado: (pedidoId: string) => void
}

// O texto guarda o pedido que o gerou: com outro pedido selecionado, ele não vale.
type Mensagem = { pedidoId: string; texto: string }

type Resultado =
  | { tipo: 'sucesso'; pedido: PedidoResposta }
  | { tipo: 'naoEncontrado' }
  | { tipo: 'conflito'; texto: string }
  | { tipo: 'freteInvalido'; texto: string }
  | { tipo: 'falha'; texto: string }

function enviar(pedidoId: string, acao: AcaoPedido): Promise<PedidoResposta> {
  switch (acao.tipo) {
    case 'validar':
      return validarPedido(pedidoId, acao.frete)
    case 'cancelar':
      return cancelarPedido(pedidoId)
    case 'concluir':
      return concluirPedido(pedidoId)
  }
}

function classificar(falha: unknown, acao: AcaoPedido): Resultado {
  if (!(falha instanceof ErroApi)) {
    return { tipo: 'falha', texto: MENSAGEM_FALHA_ACAO_PEDIDO }
  }
  const texto = falha.erro ?? MENSAGEM_FALHA_ACAO_PEDIDO
  if (falha.status === 404) {
    return { tipo: 'naoEncontrado' }
  }
  if (falha.status === 409) {
    return { tipo: 'conflito', texto }
  }
  // só o validar leva frete: o 400 dele é do campo; nas outras ações é falha comum
  return falha.status === 400 && acao.tipo === 'validar' ? { tipo: 'freteInvalido', texto } : { tipo: 'falha', texto }
}

async function postar(pedidoId: string, acao: AcaoPedido): Promise<Resultado> {
  try {
    return { tipo: 'sucesso', pedido: await enviar(pedidoId, acao) }
  } catch (falha) {
    return classificar(falha, acao)
  }
}

/**
 * `POST /api/pedidos/{id}/validar|cancelar|concluir`. Sucesso entrega o corpo da resposta (`aoSucesso`: o painel
 * passa a mostrá-lo e a lista recarrega uma vez); 409 mostra o `erro` do corpo e chama `aoConflito` com o id (recarrega
 * detalhe e lista); 404 chama `aoNaoEncontrado` (o pedido sumiu); 400 do validar vai para `erroFrete`, abaixo do
 * campo; outra falha mostra a mensagem genérica em `aviso`. Um POST em andamento bloqueia o seguinte.
 */
export function useAcaoPedido({ pedidoId, aoSucesso, aoConflito, aoNaoEncontrado }: Opcoes) {
  const [aviso, definirAviso] = useState<Mensagem | null>(null)
  const [erroFrete, definirErroFrete] = useState<Mensagem | null>(null)
  const [emAndamento, definirEmAndamento] = useState(false)
  const [pedidoDoEstado, definirPedidoDoEstado] = useState(pedidoId)
  const bloqueado = useRef(false)
  const callbacks = useRef({ aoSucesso, aoConflito, aoNaoEncontrado })

  // outro pedido selecionado: os avisos do anterior não voltam se ele for reaberto
  if (pedidoDoEstado !== pedidoId) {
    definirPedidoDoEstado(pedidoId)
    definirAviso(null)
    definirErroFrete(null)
  }

  useEffect(() => {
    callbacks.current = { aoSucesso, aoConflito, aoNaoEncontrado }
  })

  const executar = useCallback(
    async (acao: AcaoPedido) => {
      if (pedidoId === null || bloqueado.current) {
        return
      }
      bloqueado.current = true
      definirEmAndamento(true)
      definirAviso(null)
      definirErroFrete(null)
      try {
        const resultado = await postar(pedidoId, acao)
        switch (resultado.tipo) {
          case 'sucesso':
            callbacks.current.aoSucesso(resultado.pedido)
            break
          case 'naoEncontrado':
            callbacks.current.aoNaoEncontrado(pedidoId)
            break
          case 'freteInvalido':
            definirErroFrete({ pedidoId, texto: resultado.texto })
            break
          case 'conflito':
            definirAviso({ pedidoId, texto: resultado.texto })
            callbacks.current.aoConflito(pedidoId)
            break
          case 'falha':
            definirAviso({ pedidoId, texto: resultado.texto })
            break
        }
      } finally {
        bloqueado.current = false
        definirEmAndamento(false)
      }
    },
    [pedidoId],
  )

  const doPedido = (mensagem: Mensagem | null) => (mensagem?.pedidoId === pedidoId ? mensagem.texto : null)
  return { executar, emAndamento, aviso: doPedido(aviso), erroFrete: doPedido(erroFrete) }
}
