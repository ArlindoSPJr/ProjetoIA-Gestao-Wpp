import { act, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  conversa,
  fakeFetch,
  instalarEventSourceFalso,
  quadro,
} from '../../test/fakes'
import { AtendimentosPage } from './AtendimentosPage'

afterEach(() => {
  vi.useRealTimers()
})

const TEXTO_ERRO = 'Não foi possível carregar os atendimentos.'

function rotasDoQuadro() {
  return {
    'GET /api/conversas': {
      corpo: quadro({
        aguardandoHumano: [
          conversa({ conversaId: 'c1', clienteId: 'cli-1', nome: 'Mariana Souza', pedidoId: 'ped-1' }),
        ],
        humano: [conversa({ conversaId: 'c2', clienteId: 'cli-2', nome: 'Carlos Lima', estado: 'HUMANO' })],
        bot: [conversa({ conversaId: 'c3', clienteId: 'cli-3', nome: 'Ana Prado', estado: 'BOT' })],
      }),
    },
  }
}

describe('AtendimentosPage', () => {
  it('deveMostrarCadaCardNaColunaCerta_quandoQuadroCarregado', async () => {
    instalarEventSourceFalso()
    fakeFetch(rotasDoQuadro())

    render(<AtendimentosPage />)

    const espera = screen.getByRole('region', { name: 'AGUARDANDO_HUMANO' })
    const humano = screen.getByRole('region', { name: 'HUMANO' })
    const bot = screen.getByRole('region', { name: 'BOT' })
    expect(await within(espera).findByText('Mariana Souza')).toBeInTheDocument()
    expect(await within(humano).findByText('Carlos Lima')).toBeInTheDocument()
    expect(await within(bot).findByText('Ana Prado')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveMostrarTextoVazioDeCadaColuna_quandoQuadroVazio', async () => {
    instalarEventSourceFalso()
    fakeFetch({ 'GET /api/conversas': { corpo: quadro() } })

    render(<AtendimentosPage />)

    expect(await screen.findByText('Nenhuma conversa aguardando')).toBeInTheDocument()
    expect(screen.getByText('Nenhuma conversa com atendente')).toBeInTheDocument()
    expect(screen.getByText('Nenhuma conversa com o bot nas últimas 24h')).toBeInTheDocument()
  })

  it('deveNaoMostrarTextoVazio_quandoPrimeiraCargaFalha', async () => {
    instalarEventSourceFalso()
    fakeFetch({ 'GET /api/conversas': { status: 500 } })

    render(<AtendimentosPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent(TEXTO_ERRO)
    expect(screen.queryByText(/Nenhuma conversa/)).not.toBeInTheDocument()
  })

  it('deveManterQuadroAnterior_quandoRecargaFalha', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    let falhar = false
    fakeFetch({
      ...rotasDoQuadro(),
      'GET /api/conversas': () =>
        falhar ? { status: 500 } : (rotasDoQuadro()['GET /api/conversas'] as { corpo: unknown }),
    })

    render(<AtendimentosPage />)
    await screen.findByText('Mariana Souza')
    falhar = true
    act(() => FonteFalsa.instancias[0].emitir('NOVA_MENSAGEM'))

    expect(await screen.findByRole('alert')).toHaveTextContent(TEXTO_ERRO)
    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
  })

  it('deveRecarregarQuadro_quandoEventoSse', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo: quadro() } })

    render(<AtendimentosPage />)
    await screen.findByText('Nenhuma conversa aguardando')
    expect(chamadas.filter((c) => c === '/api/conversas')).toHaveLength(1)

    act(() => FonteFalsa.instancias[0].emitir('NOVA_MENSAGEM'))

    await waitFor(() => expect(chamadas.filter((c) => c === '/api/conversas')).toHaveLength(2))
  })

  it('deveRecarregarQuadro_quandoConexaoReabre', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo: quadro() } })

    render(<AtendimentosPage />)
    await screen.findByText('Nenhuma conversa aguardando')

    act(() => {
      FonteFalsa.instancias[0].falhar()
      FonteFalsa.instancias[0].abrir()
    })

    await waitFor(() => expect(chamadas.filter((c) => c === '/api/conversas')).toHaveLength(2))
  })

  it('deveMostrarSoAConversaNoCard_quandoCardTemPedidoIdEOutroNao', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasDoQuadro())

    render(<AtendimentosPage />)

    const espera = await screen.findByRole('region', { name: 'AGUARDANDO_HUMANO' })
    expect(await within(espera).findByText('Mariana Souza')).toBeInTheDocument()
    await screen.findByText('Ana Prado')
    expect(screen.queryByText(/pedido/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/carrinho/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/R\$/)).not.toBeInTheDocument()
    expect(chamadas).toEqual(['/api/conversas'])
  })

  it('deveAtualizarTempoRelativo_quandoPassaUmMinuto', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    vi.setSystemTime(new Date('2026-12-15T12:00:00Z'))
    instalarEventSourceFalso()
    fakeFetch({
      'GET /api/conversas': {
        corpo: quadro({ humano: [conversa({ estado: 'HUMANO' })] }),
      },
    })

    render(<AtendimentosPage />)
    expect(await screen.findByText('agora')).toBeInTheDocument()

    await act(async () => {
      await vi.advanceTimersByTimeAsync(60_000)
    })

    expect(screen.getByText('há 1 min')).toBeInTheDocument()
  })

  it('deveMostrarSidebarSoComAtendimentos_quandoPaginaCarrega', async () => {
    instalarEventSourceFalso()
    fakeFetch({ 'GET /api/conversas': { corpo: quadro() } })

    const { container } = render(<AtendimentosPage />)
    await screen.findByText('Nenhuma conversa aguardando')

    // o NavItem é um <a> sem href (sem papel de link): conta pelo atributo que ele sempre carrega
    const itens = container.querySelectorAll('nav [data-icone]')
    expect(itens).toHaveLength(1)
    expect(itens[0]).toHaveTextContent('Atendimentos')
    expect(itens[0]).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Atendimentos')
  })
})
