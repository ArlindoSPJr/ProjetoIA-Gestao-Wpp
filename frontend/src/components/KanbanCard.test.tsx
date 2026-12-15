import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { Avatar } from './Avatar'
import { Badge } from './Badge'
import { KanbanCard } from './KanbanCard'

function cartao(sobrescritas: Partial<Parameters<typeof KanbanCard>[0]> = {}) {
  return (
    <KanbanCard
      nome="Mariana Souza"
      telefone="+55 31 98842-1907"
      preview="Se levar 3 tem desconto?"
      carrinho="3 itens · R$ 179,70"
      tempo="há 4 min"
      avatar={<Avatar tom="acento" iniciais="MS" />}
      {...sobrescritas}
    />
  )
}

afterEach(cleanup)

describe('KanbanCard', () => {
  it('deveMostrarPreviaETempo_quandoPropsPreenchidas', () => {
    render(cartao())

    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
    expect(screen.getByText('+55 31 98842-1907')).toBeInTheDocument()
    expect(screen.getByText('Se levar 3 tem desconto?')).toBeInTheDocument()
    expect(screen.getByText('3 itens · R$ 179,70')).toBeInTheDocument()
    expect(screen.getByText('há 4 min')).toBeInTheDocument()
    expect(screen.getByText('MS')).toBeInTheDocument()
  })

  it('deveOmitirPreviaETempo_quandoVazios', () => {
    const { container } = render(cartao({ preview: '', tempo: '' }))

    expect(container.querySelector('p')).toBeNull()
    expect(screen.queryByText('há 4 min')).not.toBeInTheDocument()
    expect(screen.getByText('3 itens · R$ 179,70')).toBeInTheDocument()
  })

  it('deveMarcarSelecionado_quandoSelecionadoVerdadeiro', () => {
    const { container, rerender } = render(cartao({ selecionado: true }))
    expect(container.firstElementChild).toHaveAttribute('data-selecionado', 'sim')

    rerender(cartao())
    expect(container.firstElementChild).toHaveAttribute('data-selecionado', 'nao')
  })

  it('deveRenderizarBadge_quandoPassado', () => {
    render(cartao({ badge: <Badge estado="espera" label="PEDIDO #1042 · AGUARDANDO_VALIDACAO" /> }))

    expect(screen.getByText('PEDIDO #1042 · AGUARDANDO_VALIDACAO')).toBeInTheDocument()
  })
})
