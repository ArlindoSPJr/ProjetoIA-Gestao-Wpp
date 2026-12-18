import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { categoria, fakeFetch, instalarEventSourceFalso, paginaDePedidos, quadro } from '../test/fakes'
import { App } from './App'

function rotas() {
  instalarEventSourceFalso()
  return fakeFetch({
    'GET /api/conversas': { corpo: quadro() },
    'GET /api/pedidos': { corpo: paginaDePedidos() },
    'GET /api/categorias': { corpo: [categoria()] },
  })
}

describe('App', () => {
  it('deveComecarEmAtendimentosComOsTresItensNoMenu_quandoMontar', async () => {
    rotas()

    const { container } = render(<App />)

    expect(await screen.findByText('Nenhuma conversa aguardando')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Atendimentos')
    const itens = container.querySelectorAll('nav [data-icone]')
    expect([...itens].map((item) => item.textContent)).toEqual(['Atendimentos', 'Pedidos', 'Categorias'])
    expect(screen.getByRole('link', { name: 'Atendimentos' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Pedidos' })).not.toHaveAttribute('aria-current')
  })

  it('deveTrocarDeTelaSemRecarregar_quandoClicarNoMenu', async () => {
    const { chamadas } = rotas()
    render(<App />)
    await screen.findByText('Nenhuma conversa aguardando')

    await userEvent.click(screen.getByRole('link', { name: 'Pedidos' }))

    expect(await screen.findByText('#42')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Pedidos')
    expect(screen.getByRole('link', { name: 'Pedidos' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Atendimentos' })).not.toHaveAttribute('aria-current')
    expect(chamadas).toContain('/api/pedidos?pagina=0')

    await userEvent.click(screen.getByRole('link', { name: 'Atendimentos' }))

    expect(await screen.findByText('Nenhuma conversa aguardando')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Atendimentos')
    expect(screen.getByRole('link', { name: 'Atendimentos' })).toHaveAttribute('aria-current', 'page')
  })

  it('deveAbrirACategorias_quandoClicarNoMenu', async () => {
    const { chamadas } = rotas()
    render(<App />)
    await screen.findByText('Nenhuma conversa aguardando')

    await userEvent.click(screen.getByRole('link', { name: 'Categorias' }))

    expect(await screen.findByText('Camisas')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Categorias')
    expect(screen.getByRole('link', { name: 'Categorias' })).toHaveAttribute('aria-current', 'page')
    expect(chamadas).toContain('/api/categorias')
  })
})
