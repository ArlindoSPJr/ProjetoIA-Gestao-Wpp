import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { Avatar } from './Avatar'
import { KanbanCard } from './KanbanCard'

function cartao(sobrescritas: Partial<Parameters<typeof KanbanCard>[0]> = {}) {
  return (
    <KanbanCard
      nome="Mariana Souza"
      telefone="+55 31 98842-1907"
      preview="Se levar 3 tem desconto?"
      tempo="há 4 min"
      avatar={<Avatar tom="acento" iniciais="MS" />}
      {...sobrescritas}
    />
  )
}

describe('KanbanCard', () => {
  it('deveMostrarPreviaETempo_quandoPropsPreenchidas', () => {
    render(cartao())

    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
    expect(screen.getByText('+55 31 98842-1907')).toBeInTheDocument()
    expect(screen.getByText('Se levar 3 tem desconto?')).toBeInTheDocument()
    expect(screen.getByText('há 4 min')).toBeInTheDocument()
    expect(screen.getByText('MS')).toBeInTheDocument()
  })

  it('deveOmitirPreviaETempo_quandoVazios', () => {
    const { container } = render(cartao({ preview: '', tempo: '' }))

    expect(container.querySelector('p')).toBeNull()
    expect(screen.queryByText('há 4 min')).not.toBeInTheDocument()
  })

  it('deveMarcarSelecionado_quandoSelecionadoVerdadeiro', () => {
    const { container, rerender } = render(cartao({ selecionado: true }))
    expect(container.firstElementChild).toHaveAttribute('data-selecionado', 'sim')

    rerender(cartao())
    expect(container.firstElementChild).toHaveAttribute('data-selecionado', 'nao')
  })

  it('deveChamarAoSelecionar_quandoClicar', async () => {
    const aoSelecionar = vi.fn()
    render(cartao({ aoSelecionar }))

    await userEvent.click(screen.getByRole('button'))

    expect(aoSelecionar).toHaveBeenCalledTimes(1)
  })

  it.each([['{Enter}'], [' ']])('deveChamarAoSelecionar_quandoEnterOuEspaco %j', async (tecla) => {
    const aoSelecionar = vi.fn()
    render(cartao({ aoSelecionar }))
    screen.getByRole('button').focus()

    await userEvent.keyboard(tecla)

    expect(aoSelecionar).toHaveBeenCalledTimes(1)
  })

  it('deveNaoChamarAoSelecionar_quandoOutraTecla', async () => {
    const aoSelecionar = vi.fn()
    render(cartao({ aoSelecionar }))
    screen.getByRole('button').focus()

    await userEvent.keyboard('a')

    expect(aoSelecionar).not.toHaveBeenCalled()
  })

  it('deveRefletirSelecaoEmAriaPressed_quandoSelecionadoMuda', () => {
    const { rerender } = render(cartao({ selecionado: true }))
    expect(screen.getByRole('button')).toHaveAttribute('aria-pressed', 'true')

    rerender(cartao())
    expect(screen.getByRole('button')).toHaveAttribute('aria-pressed', 'false')
  })
})
