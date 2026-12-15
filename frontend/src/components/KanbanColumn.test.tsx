import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { CartaoConversa } from '../hooks/useQuadro'
import { carrinho, conversa, pedido } from '../../test/fakes'
import { KanbanColumn } from './KanbanColumn'

const AGORA = Date.parse('2026-12-15T12:04:00Z')

function coluna(cartoes: CartaoConversa[]) {
  return (
    <KanbanColumn
      tom="espera"
      titulo="AGUARDANDO_HUMANO"
      textoVazio="Nenhuma conversa aguardando"
      agora={AGORA}
      cartoes={cartoes}
    />
  )
}

describe('KanbanColumn', () => {
  it('deveMostrarTextoVazio_quandoSemCartoes', () => {
    render(coluna([]))

    expect(screen.getByText('Nenhuma conversa aguardando')).toBeInTheDocument()
    expect(screen.getByText('AGUARDANDO_HUMANO')).toBeInTheDocument()
    expect(screen.getByText('0')).toBeInTheDocument()
  })

  it('deveMostrarContadorECartoes_quandoHaConversas', () => {
    render(
      coluna([
        conversa({ conversaId: 'c1', nome: 'Mariana Souza' }),
        conversa({ conversaId: 'c2', nome: 'Pedro Lima' }),
      ]),
    )

    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
    expect(screen.getByText('MS')).toBeInTheDocument()
    expect(screen.getByText('Pedro Lima')).toBeInTheDocument()
    expect(screen.getAllByText('há 4 min')).toHaveLength(2)
    expect(screen.queryByText('Nenhuma conversa aguardando')).not.toBeInTheDocument()
  })

  it('deveMostrarSeloDoPedido_quandoCartaoTemPedido', () => {
    render(coluna([{ ...conversa({ pedidoId: 'ped-1' }), pedido: pedido() }]))

    expect(screen.getByText('PEDIDO #1042 · AGUARDANDO_VALIDACAO')).toBeInTheDocument()
  })

  it('deveOmitirSelo_quandoSemPedido', () => {
    render(coluna([conversa()]))

    expect(screen.queryByText(/PEDIDO #/)).not.toBeInTheDocument()
  })

  it('deveMostrarResumoDoCarrinho_quandoCarrinhoNoResultado', () => {
    render(coluna([{ ...conversa(), carrinho: carrinho() }]))

    expect(screen.getByText('2 itens · R$ 179,70')).toBeInTheDocument()
  })

  it('deveMostrarCarrinhoVazio_quandoSemCarrinhoNoResultado', () => {
    render(coluna([conversa()]))

    expect(screen.getByText('carrinho vazio')).toBeInTheDocument()
  })

  it('devePrefixarBot_quandoUltimaMensagemEDoBot', () => {
    render(
      coluna([
        conversa({
          ultimaMensagem: { texto: 'Temos no M', autor: 'BOT', criadoEm: '2026-12-15T12:00:00Z' },
        }),
      ]),
    )

    expect(screen.getByText('Bot: Temos no M')).toBeInTheDocument()
  })

  it('deveOmitirPreviaETempo_quandoConversaSemMensagem', () => {
    const { container } = render(coluna([conversa({ ultimaMensagem: null })]))

    expect(container.querySelector('p')).toBeNull()
    expect(screen.queryByText(/há |agora/)).not.toBeInTheDocument()
  })

  it('deveOmitirTextoVazio_quandoColunaVaziaSemTexto', () => {
    const { container } = render(
      <KanbanColumn tom="bot" titulo="BOT" textoVazio="" agora={AGORA} cartoes={[]} />,
    )

    expect(container.querySelector('p')).toBeNull()
  })
})
