import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  carrinhoResposta,
  conversa,
  detalheDaConversa,
  fakeFetch,
  instalarEventSourceFalso,
  pedidoResposta,
  quadro,
} from '../../test/fakes'
import type { Rota } from '../../test/fakes'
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

const NOME_PAINEL = 'Detalhe da conversa'

function rotasComDetalhe(extras: Parameters<typeof fakeFetch>[0] = {}) {
  return {
    ...rotasDoQuadro(),
    'GET /api/conversas/c1': { corpo: detalheDaConversa({ conversaId: 'c1', pedidoId: 'ped-1' }) },
    'GET /api/conversas/c2': {
      corpo: detalheDaConversa({ conversaId: 'c2', estado: 'HUMANO', motivos: [], chamadoCriadoEm: null }),
    },
    'GET /api/pedidos/ped-1': { corpo: pedidoResposta({ numero: 42 }) },
    'GET /api/carrinhos': { corpo: carrinhoResposta({ clienteId: 'cli-2' }) },
    ...extras,
  }
}

function painelAberto() {
  return screen.getByRole('complementary', { name: NOME_PAINEL })
}

function contar(chamadas: string[], url: string) {
  return chamadas.filter((c) => c === url).length
}

describe('AtendimentosPage com painel lateral', () => {
  it('deveMostrarPainelComEstadoVazio_quandoNenhumaConversaSelecionada', async () => {
    instalarEventSourceFalso()
    fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await screen.findByText('Mariana Souza')

    expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
    expect(within(painelAberto()).queryByRole('button')).not.toBeInTheDocument()
  })

  it('deveMostrarTopoDoCardNaHoraECarregandoNasSecoes_quandoCardClicadoAntesDasRespostas', async () => {
    instalarEventSourceFalso()
    let liberarChamado: () => void = () => {}
    let liberarPedido: () => void = () => {}
    const { chamadas } = fakeFetch(
      rotasComDetalhe({
        'GET /api/conversas/c1': () =>
          new Promise<Rota>((resolver) => {
            liberarChamado = () => resolver({ corpo: detalheDaConversa({ conversaId: 'c1', pedidoId: 'ped-1' }) })
          }),
        'GET /api/pedidos/ped-1': () =>
          new Promise<Rota>((resolver) => {
            liberarPedido = () => resolver({ corpo: pedidoResposta({ numero: 42 }) })
          }),
      }),
    )
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))

    const painel = within(painelAberto())
    expect(painel.getByText('Mariana Souza')).toBeInTheDocument()
    expect(painel.getByText('+55 31 98842-1907')).toBeInTheDocument()
    expect(painel.getByText('AGUARDANDO_HUMANO')).toBeInTheDocument()
    expect(painel.getAllByText('Carregando…')).toHaveLength(2)
    expect(chamadas.slice(1)).toEqual(['/api/conversas/c1', '/api/pedidos/ped-1'])
    await act(async () => {
      liberarPedido()
    })
    expect(await painel.findByText('Pedido #42')).toBeInTheDocument()
    expect(painel.getAllByText('Carregando…')).toHaveLength(1)
    await act(async () => {
      liberarChamado()
    })
    expect(await painel.findByText('Pedido finalizado')).toBeInTheDocument()
    expect(painel.queryByText('Carregando…')).not.toBeInTheDocument()
  })

  it('deveVoltarAoEstadoVazio_quandoClicaEmFechar', async () => {
    instalarEventSourceFalso()
    fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(painelAberto()).findByText('Pedido #42')

    await userEvent.click(within(painelAberto()).getByRole('button', { name: 'Fechar' }))

    expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
    expect(within(painelAberto()).queryByText('Pedido #42')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Mariana Souza/ })).not.toHaveAttribute('data-selecionado', 'sim')
  })

  it('deveMostrarPedidoComFormasSemBuscarCarrinho_quandoCardAguardandoComPedidoIdEClicado', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))

    const painel = within(await screen.findByRole('complementary', { name: NOME_PAINEL }))
    expect(await painel.findByText('Pedido #42')).toBeInTheDocument()
    expect(painel.getByText('Entrega: Entrega em casa')).toBeInTheDocument()
    expect(painel.getByText('Pagamento: Pix')).toBeInTheDocument()
    expect(painel.getByRole('button', { name: 'Assumir atendimento' })).toBeInTheDocument()
    expect(chamadas).toContain('/api/conversas/c1')
    expect(chamadas).toContain('/api/pedidos/ped-1')
    expect(chamadas.some((c) => c.startsWith('/api/carrinhos'))).toBe(false)
  })

  it('deveMostrarItensDoCarrinhoSemPedidoENaoMostrarBotao_quandoCardHumanoSemPedidoIdEClicado', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Carlos Lima/ }))

    const painel = within(await screen.findByRole('complementary', { name: NOME_PAINEL }))
    expect(await painel.findByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(painel.getByText(/119,80/)).toBeInTheDocument()
    expect(painel.getByText(/159,70/)).toBeInTheDocument()
    expect(painel.queryByRole('button', { name: 'Assumir atendimento' })).not.toBeInTheDocument()
    expect(chamadas).toContain('/api/carrinhos?clienteId=cli-2')
    expect(chamadas.some((c) => c.startsWith('/api/pedidos'))).toBe(false)
  })

  it('deveMostrarCarrinhoVazio_quandoCarrinhoDoClienteSemItens', async () => {
    instalarEventSourceFalso()
    fakeFetch(
      rotasComDetalhe({
        'GET /api/carrinhos': {
          corpo: carrinhoResposta({ clienteId: 'cli-2', quantidadeItens: 0, total: 0, itens: [] }),
        },
      }),
    )
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Carlos Lima/ }))

    expect(await within(await screen.findByRole('complementary', { name: NOME_PAINEL })).findByText('Carrinho vazio')).toBeInTheDocument()
  })

  it('deveMostrarCardEmHumanoAntesDoPostESoRecarregarOQuadroPeloSse_quandoClicaEmAssumir', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    let assumida = false
    let liberarPost: () => void = () => {}
    const { chamadas } = fakeFetch(
      rotasComDetalhe({
        'GET /api/conversas': () => ({
          corpo: quadro({
            aguardandoHumano: assumida
              ? []
              : [conversa({ conversaId: 'c1', clienteId: 'cli-1', nome: 'Mariana Souza', pedidoId: 'ped-1' })],
            humano: [
              ...(assumida
                ? [
                    conversa({
                      conversaId: 'c1',
                      clienteId: 'cli-1',
                      nome: 'Mariana Souza',
                      pedidoId: 'ped-1',
                      estado: 'HUMANO',
                    }),
                  ]
                : []),
              conversa({ conversaId: 'c2', clienteId: 'cli-2', nome: 'Carlos Lima', estado: 'HUMANO' }),
            ],
          }),
        }),
        'POST /api/conversas/c1/assumir': () =>
          new Promise<Rota>((resolver) => {
            liberarPost = () => {
              assumida = true
              resolver({ status: 204 })
            }
          }),
      }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(painelAberto()).findByText('Pedido #42')

    await userEvent.click(within(painelAberto()).getByRole('button', { name: 'Assumir atendimento' }))

    // antes do 204: o card já está no topo de HUMANO e o painel mostra HUMANO
    const humano = screen.getByRole('region', { name: 'HUMANO' })
    expect(within(humano).getAllByRole('button').map((b) => b.textContent)).toEqual([
      expect.stringContaining('Mariana Souza'),
      expect.stringContaining('Carlos Lima'),
    ])
    expect(within(screen.getByRole('region', { name: 'AGUARDANDO_HUMANO' })).queryByText('Mariana Souza')).not.toBeInTheDocument()
    expect(within(painelAberto()).getByText('HUMANO')).toBeInTheDocument()
    expect(within(painelAberto()).queryByRole('button', { name: 'Assumir atendimento' })).not.toBeInTheDocument()
    // depois do 204: nenhuma requisição por causa dele
    const antes = chamadas.length
    await act(async () => {
      liberarPost()
    })
    expect(chamadas).toHaveLength(antes)
    expect(contar(chamadas, '/api/conversas')).toBe(1)
    // o SSE da própria conversa recarrega só o quadro: o painel não busca nada
    act(() =>
      FonteFalsa.instancias[0].emitir('CONVERSA_ASSUMIDA', { tipo: 'CONVERSA_ASSUMIDA', clienteId: 'cli-1' }),
    )
    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(contar(chamadas, '/api/conversas/c1')).toBe(1)
    expect(contar(chamadas, '/api/pedidos/ped-1')).toBe(1)
    expect(within(painelAberto()).getByText('HUMANO')).toBeInTheDocument()
  })

  it('deveDesfazerMostrarMensagemDoErroERecarregarSoOQuadro_quandoAssumirRetorna409', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(
      rotasComDetalhe({
        'POST /api/conversas/c1/assumir': {
          status: 409,
          corpo: { erro: 'Esta conversa não está aguardando atendente' },
        },
      }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    const painel = within(await screen.findByRole('complementary', { name: NOME_PAINEL }))
    await painel.findByText('Pedido #42')

    await userEvent.click(await painel.findByRole('button', { name: 'Assumir atendimento' }))

    expect(await painel.findByText('Esta conversa não está aguardando atendente')).toBeInTheDocument()
    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    // desfeito: o card voltou para a coluna de espera e o painel mostra o Assumir de novo
    expect(within(screen.getByRole('region', { name: 'AGUARDANDO_HUMANO' })).getByText('Mariana Souza')).toBeInTheDocument()
    expect(painel.getByRole('button', { name: 'Assumir atendimento' })).toBeInTheDocument()
    expect(contar(chamadas, '/api/conversas/c1')).toBe(1)
  })

  it('deveDesfazerFecharPainelERecarregarQuadro_quandoAssumirRetorna404', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(
      rotasComDetalhe({
        'POST /api/conversas/c1/assumir': { status: 404, corpo: { erro: 'Conversa não encontrada' } },
      }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    const painel = within(await screen.findByRole('complementary', { name: NOME_PAINEL }))

    await userEvent.click(await painel.findByRole('button', { name: 'Assumir atendimento' }))

    await waitFor(() =>
      expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument(),
    )
    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(within(screen.getByRole('region', { name: 'AGUARDANDO_HUMANO' })).getByText('Mariana Souza')).toBeInTheDocument()
  })

  it('deveManterPainelDaOutraConversa_quandoAssumirRetorna404DepoisDeTrocarDeCard', async () => {
    instalarEventSourceFalso()
    let liberar404: () => void = () => {}
    const { chamadas } = fakeFetch(
      rotasComDetalhe({
        'POST /api/conversas/c1/assumir': () =>
          new Promise<Rota>((resolver) => {
            liberar404 = () => resolver({ status: 404, corpo: { erro: 'Conversa não encontrada' } })
          }),
      }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await userEvent.click(await within(painelAberto()).findByRole('button', { name: 'Assumir atendimento' }))
    await userEvent.click(screen.getByRole('button', { name: /Carlos Lima/ }))
    await within(painelAberto()).findByText('Camiseta Polo Azul M')

    await act(async () => {
      liberar404()
    })

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(within(painelAberto()).getByText('Carlos Lima')).toBeInTheDocument()
    expect(within(painelAberto()).getByText('Camiseta Polo Azul M')).toBeInTheDocument()
  })

  it('deveDesfazerEMostrarMensagemGenericaSemRecarregar_quandoAssumirFalhaPorRede', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(
      rotasComDetalhe({ 'POST /api/conversas/c1/assumir': { erro: new Error('rede fora') } }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    const painel = within(await screen.findByRole('complementary', { name: NOME_PAINEL }))
    await painel.findByText('Pedido #42')
    const antes = chamadas.length

    await userEvent.click(await painel.findByRole('button', { name: 'Assumir atendimento' }))

    expect(await painel.findByText(TEXTO_ERRO)).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'AGUARDANDO_HUMANO' })).getByText('Mariana Souza')).toBeInTheDocument()
    expect(painel.getByRole('button', { name: 'Assumir atendimento' })).toBeInTheDocument()
    expect(chamadas.slice(antes)).toEqual(['/api/conversas/c1/assumir'])
  })

  it('deveMostrarMensagemDeErro_quandoPedidoDoDetalheRetorna500', async () => {
    instalarEventSourceFalso()
    fakeFetch(rotasComDetalhe({ 'GET /api/pedidos/ped-1': { status: 500 } }))
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))

    expect(await screen.findByRole('alert')).toHaveTextContent(TEXTO_ERRO)
    expect(within(painelAberto()).getByText('Mariana Souza')).toBeInTheDocument()
    expect(within(painelAberto()).queryByText('Pedido #42')).not.toBeInTheDocument()
    expect(within(painelAberto()).getByText(TEXTO_ERRO)).toBeInTheDocument()
    expect(within(painelAberto()).getByRole('button', { name: 'Fechar' })).toBeInTheDocument()
    // o topo do card (com o Assumir) e o chamado, que deram certo, continuam
    expect(within(painelAberto()).getByRole('button', { name: 'Assumir atendimento' })).toBeInTheDocument()
    expect(within(painelAberto()).getByText('Mariana Souza')).toBeInTheDocument()
    expect(await within(painelAberto()).findByText('Pedido finalizado')).toBeInTheDocument()
  })

  async function abrirMariana() {
    const FonteFalsa = instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(await screen.findByRole('complementary', { name: NOME_PAINEL })).findByText('Pedido #42')
    return { fonte: FonteFalsa.instancias[0], chamadas }
  }

  it('deveRecarregarQuadroEPainel_quandoNovaMensagemDoClienteDaConversaAberta', async () => {
    const { fonte, chamadas } = await abrirMariana()

    act(() => fonte.emitir('NOVA_MENSAGEM', { tipo: 'NOVA_MENSAGEM', clienteId: 'cli-1' }))

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    await waitFor(() => expect(contar(chamadas, '/api/conversas/c1')).toBe(2))
    await waitFor(() => expect(contar(chamadas, '/api/pedidos/ped-1')).toBe(2))
  })

  it('deveRecarregarSoOQuadro_quandoEventoDeOutroCliente', async () => {
    const { fonte, chamadas } = await abrirMariana()

    act(() => fonte.emitir('NOVA_MENSAGEM', { tipo: 'NOVA_MENSAGEM', clienteId: 'cli-2' }))

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(contar(chamadas, '/api/conversas/c1')).toBe(1)
    expect(contar(chamadas, '/api/pedidos/ped-1')).toBe(1)
  })

  it('deveRecarregarSoOQuadro_quandoConversaAssumidaDoClienteDaConversaAberta', async () => {
    const { fonte, chamadas } = await abrirMariana()

    act(() => fonte.emitir('CONVERSA_ASSUMIDA', { tipo: 'CONVERSA_ASSUMIDA', clienteId: 'cli-1' }))

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(contar(chamadas, '/api/conversas/c1')).toBe(1)
    expect(contar(chamadas, '/api/pedidos/ped-1')).toBe(1)
  })

  it('deveRecarregarQuadroEDetalheAberto_quandoConexaoReabre', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(await screen.findByRole('complementary', { name: NOME_PAINEL })).findByText('Pedido #42')

    act(() => {
      FonteFalsa.instancias[0].falhar()
      FonteFalsa.instancias[0].abrir()
    })

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    await waitFor(() => expect(contar(chamadas, '/api/conversas/c1')).toBe(2))
    await waitFor(() => expect(contar(chamadas, '/api/pedidos/ped-1')).toBe(2))
  })

  it('deveFecharPainel_quandoDetalheRetorna404', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(
      rotasComDetalhe({ 'GET /api/conversas/c1': { status: 404, corpo: { erro: 'Conversa não encontrada' } } }),
    )
    render(<AtendimentosPage />)

    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))

    await waitFor(() => expect(contar(chamadas, '/api/conversas')).toBe(2))
    expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveTrocarDetalhe_quandoOutroCardEClicado', async () => {
    instalarEventSourceFalso()
    fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(await screen.findByRole('complementary', { name: NOME_PAINEL })).findByText('Pedido #42')

    await userEvent.click(screen.getByRole('button', { name: /Carlos Lima/ }))

    expect(await within(painelAberto()).findByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(within(painelAberto()).queryByText('Pedido #42')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Carlos Lima/ })).toHaveAttribute('data-selecionado', 'sim')
    expect(screen.getByRole('button', { name: /Mariana Souza/ })).not.toHaveAttribute('data-selecionado', 'sim')
  })

  it('deveVoltarAoEstadoVazio_quandoCardSelecionadoSomeDoQuadroRecarregado', async () => {
    const FonteFalsa = instalarEventSourceFalso()
    let sumiu = false
    fakeFetch(
      rotasComDetalhe({
        'GET /api/conversas': () => ({
          corpo: sumiu
            ? quadro({ humano: [conversa({ conversaId: 'c2', clienteId: 'cli-2', nome: 'Carlos Lima', estado: 'HUMANO' })] })
            : rotasDoQuadro()['GET /api/conversas'].corpo,
        }),
      }),
    )
    render(<AtendimentosPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Mariana Souza/ }))
    await within(painelAberto()).findByText('Pedido #42')
    sumiu = true

    act(() => FonteFalsa.instancias[0].emitir('NOVA_MENSAGEM'))

    await waitFor(() =>
      expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument(),
    )
    expect(screen.queryByText('Mariana Souza')).not.toBeInTheDocument()
    expect(within(painelAberto()).queryByRole('button', { name: 'Fechar' })).not.toBeInTheDocument()
    // a seleção se desfez de verdade: o card que volta ao quadro não reabre o painel
    sumiu = false
    act(() => FonteFalsa.instancias[0].emitir('NOVA_MENSAGEM'))
    expect(await screen.findByRole('button', { name: /Mariana Souza/ })).not.toHaveAttribute('data-selecionado', 'sim')
    expect(within(painelAberto()).getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
  })

  it('deveBuscarSoChamadoECarrinhoEmParalelo_quandoCardSemPedidoIdEClicado', async () => {
    instalarEventSourceFalso()
    const { chamadas } = fakeFetch(rotasComDetalhe())
    render(<AtendimentosPage />)
    await screen.findByText('Carlos Lima')

    await userEvent.click(screen.getByRole('button', { name: /Carlos Lima/ }))

    await within(painelAberto()).findByText('Camiseta Polo Azul M')
    expect(chamadas.slice(1)).toEqual(['/api/conversas/c2', '/api/carrinhos?clienteId=cli-2'])
  })
})
