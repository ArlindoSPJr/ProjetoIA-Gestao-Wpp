import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { NavItem } from './NavItem'

describe('NavItem', () => {
  it('deveMarcarComoAtivo_quandoAtivoVerdadeiro', () => {
    render(<NavItem ativo icone="atendimentos" label="Atendimentos" />)

    const item = screen.getByText('Atendimentos').closest('a')
    expect(item).toHaveAttribute('aria-current', 'page')
    expect(item).toHaveAttribute('data-ativo', 'sim')
  })

  it('deveMarcarComoNaoAtivo_quandoAtivoFalso', () => {
    render(<NavItem ativo={false} icone="atendimentos" label="Atendimentos" />)

    const item = screen.getByText('Atendimentos').closest('a')
    expect(item).not.toHaveAttribute('aria-current')
    expect(item).toHaveAttribute('data-ativo', 'nao')
  })
})
