import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { EstadoConversa } from '../api/tipos'
import { PanelHeader } from './PanelHeader'

describe('PanelHeader', () => {
  it('deveMostrarIniciaisNomeETelefone_quandoRenderizado', () => {
    render(<PanelHeader nome="Mariana Souza" telefone="+55 31 98842-1907" estado="BOT" />)

    expect(screen.getByText('MS')).toBeInTheDocument()
    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
    expect(screen.getByText('+55 31 98842-1907')).toBeInTheDocument()
  })

  it.each<[EstadoConversa, string]>([
    ['AGUARDANDO_HUMANO', 'espera'],
    ['HUMANO', 'humano'],
    ['BOT', 'bot'],
  ])('deveUsarBadgeDoEstado_quandoEstado%s', (estado, tom) => {
    render(<PanelHeader nome="Mariana Souza" telefone="+55" estado={estado} />)

    expect(screen.getByText(estado).closest('[data-estado]')).toHaveAttribute('data-estado', tom)
  })
})
