import { fireEvent, render, screen } from '@testing-library/react'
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
    const naoCancelado = fireEvent.click(item)

    expect(aoClicar).toHaveBeenCalledTimes(1)
    // preventDefault: o link não navega nem recarrega a página
    expect(naoCancelado).toBe(false)
    expect(item).toHaveAttribute('data-icone', 'pedidos')
  })

  it('deveMostrarOIconeDeCategorias_quandoIconeCategorias', () => {
    render(<NavItem icone="categorias" label="Categorias" />)

    expect(screen.getByRole('link', { name: 'Categorias' })).toHaveAttribute('data-icone', 'categorias')
  })
})
