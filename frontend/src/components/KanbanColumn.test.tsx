import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Conversa } from '../api/tipos'
import { conversa } from '../../test/fakes'
import { KanbanColumn } from './KanbanColumn'

const AGORA = Date.parse('2026-12-15T12:04:00Z')

function coluna(cartoes: Conversa[]) {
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

  it('deveMarcarSelecionadoEChamarAoSelecionarComId_quandoCartaoClicado', async () => {
    const aoSelecionar = vi.fn()
    render(
      <KanbanColumn
        tom="espera"
        titulo="AGUARDANDO_HUMANO"
        textoVazio=""
        agora={AGORA}
        cartoes={[
          conversa({ conversaId: 'c1', nome: 'Mariana Souza' }),
          conversa({ conversaId: 'c2', nome: 'Pedro Lima' }),
        ]}
        selecionadaId="c1"
        aoSelecionar={aoSelecionar}
      />,
    )

    const [primeiro, segundo] = screen.getAllByRole('button')
    expect(primeiro).toHaveAttribute('data-selecionado', 'sim')
    expect(segundo).toHaveAttribute('data-selecionado', 'nao')

    await userEvent.click(screen.getByText('Pedro Lima'))

    expect(aoSelecionar).toHaveBeenCalledWith('c2')
  })
})
