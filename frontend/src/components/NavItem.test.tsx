import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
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

  it('deveChamarAoClicarSemNavegar_quandoItemClicado', async () => {
    const aoClicar = vi.fn()
    render(<NavItem icone="pedidos" label="Pedidos" aoClicar={aoClicar} />)

    const item = screen.getByRole('link', { name: 'Pedidos' })
    await userEvent.click(item)

    expect(aoClicar).toHaveBeenCalledTimes(1)
    expect(item).toHaveAttribute('data-icone', 'pedidos')
  })
})
