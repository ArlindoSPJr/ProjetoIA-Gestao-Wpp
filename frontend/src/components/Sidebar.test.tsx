import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Sidebar } from './Sidebar'

describe('Sidebar', () => {
  it('deveMostrarOGrupoLojaComSeusItens_quandoLojaInformada', () => {
    render(<Sidebar loja={<a href="#">Configurações</a>}><a href="#">Pedidos</a></Sidebar>)

    expect(screen.getByText('LOJA')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Configurações' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Pedidos' })).toBeInTheDocument()
  })

  it('deveEsconderOGrupoLoja_quandoLojaNaoInformada', () => {
    render(<Sidebar><a href="#">Pedidos</a></Sidebar>)

    expect(screen.queryByText('LOJA')).not.toBeInTheDocument()
    expect(screen.getByText('MENU PRINCIPAL')).toBeInTheDocument()
  })
})
