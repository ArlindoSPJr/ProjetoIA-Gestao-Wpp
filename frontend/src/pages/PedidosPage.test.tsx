import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import {
  fakeFetch,
  instalarEventSourceFalso,
  paginaDePedidos,
  pedidoNaLista,
  pedidoResposta,
} from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { PedidosPage } from './PedidosPage'

const NOME_PAINEL = 'Detalhe do pedido'

const parametro = (url: string, nome: string) => new URL(url, 'http://x').searchParams.get(nome)

// Lista de 37 pedidos, 10 por página: a rota devolve a fatia da página pedida (e só do status pedido).
function rotaDeTrintaESete(url: string): Rota {
  const pagina = Number(parametro(url, 'pagina'))
  const status = parametro(url, 'status')
  const quantidade = Math.max(0, Math.min(10, 37 - pagina * 10))
  return {
    corpo: paginaDePedidos({
      pagina,
      totalPedidos: 37,
      pedidos: Array.from({ length: quantidade }, (_, i) =>
        pedidoNaLista({
          id: `ped-${pagina}-${i}`,
          numero: 37 - pagina * 10 - i,
          status: (status as 'CANCELADO' | null) ?? 'AGUARDANDO_VALIDACAO',
        }),
      ),
    }),
  }
}

describe('PedidosPage', () => {
  it('deveMostrarCadaPedidoNaTabela_quandoListaCarregada', async () => {
    fakeFetch({
      'GET /api/pedidos': {
        corpo: paginaDePedidos({
          totalPedidos: 2,
          pedidos: [
            pedidoNaLista({ id: 'a', numero: 42, cliente: 'Mariana Souza', quantidadeItens: 3, total: 159.7 }),
            pedidoNaLista({
              id: 'b',
              numero: 41,
              cliente: 'Carlos Lima',
              quantidadeItens: 1,
              total: 39.9,
              status: 'CONCLUIDO',
            }),
          ],
        }),
      },
    })

    render(<PedidosPage />)

    const linhaA = (await screen.findByText('#42')).closest('tr') as HTMLElement
    expect(within(linhaA).getByText('Mariana Souza')).toBeInTheDocument()
    expect(within(linhaA).getByText('MS')).toBeInTheDocument()
    expect(within(linhaA).getByText('3')).toBeInTheDocument()
    expect(within(linhaA).getByText(/R\$\s159,70/)).toBeInTheDocument()
    expect(within(linhaA).getByText('Aguardando validação').closest('[data-estado]')).toHaveAttribute(
      'data-estado',
      'espera',
    )
    expect(within(linhaA).getByText(/^(hoje|\d\d\/\d\d) \d\d:\d\d$/)).toBeInTheDocument()
    const linhaB = screen.getByText('#41').closest('tr') as HTMLElement
    expect(within(linhaB).getByText('Concluído').closest('[data-estado]')).toHaveAttribute('data-estado', 'ok')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Pedidos')
  })

  it('deveMostrarNenhumPedido_quandoPaginaVazia', async () => {
    fakeFetch({ 'GET /api/pedidos': { corpo: paginaDePedidos({ pedidos: [], totalPedidos: 0 }) } })

    render(<PedidosPage />)

    expect(await screen.findByText('Nenhum pedido')).toBeInTheDocument()
    expect(screen.getByText('0 de 0')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeDisabled()
  })

  it('deveMostrarZeroDeTotalEPermitirVoltar_quandoPaginaAlemDoFim', async () => {
    fakeFetch({
      'GET /api/pedidos': (url) =>
        parametro(url, 'pagina') === '0'
          ? rotaDeTrintaESete(url)
          : { corpo: paginaDePedidos({ pagina: 1, totalPedidos: 12, pedidos: [] }) },
    })
    render(<PedidosPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Próxima' }))

    expect(await screen.findByText('0 de 12')).toBeInTheDocument()
    expect(screen.getByText('Nenhum pedido')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeDisabled()
  })

  it('deveDesabilitarProxima_quandoTotalEMultiploDoTamanhoDaPagina', async () => {
    fakeFetch({
      'GET /api/pedidos': {
        corpo: paginaDePedidos({
          totalPedidos: 10,
          pedidos: Array.from({ length: 10 }, (_, i) => pedidoNaLista({ id: `p${i}`, numero: i + 1 })),
        }),
      },
    })
    render(<PedidosPage />)

    expect(await screen.findByText('1–10 de 10')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeDisabled()
  })

  it('deveMostrarCarregandoSemNenhumPedido_quandoListaAindaNaoChegou', async () => {
    fakeFetch({ 'GET /api/pedidos': () => new Promise<Rota>(() => {}) })

    render(<PedidosPage />)

    expect(await screen.findByText('Carregando…')).toBeInTheDocument()
    expect(screen.queryByText('Nenhum pedido')).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveMostrarAlertaDeFalha_quandoCargaDaListaFalha', async () => {
    fakeFetch({ 'GET /api/pedidos': { status: 500 } })

    render(<PedidosPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível carregar os pedidos.')
    // falha de carga não é lista vazia nem carga em andamento
    expect(screen.queryByText('Nenhum pedido')).not.toBeInTheDocument()
    expect(screen.queryByText('Carregando…')).not.toBeInTheDocument()
  })

  it('devePaginarComRodapeEBotoesDesabilitadosNasPontas_quandoTrintaESeteNaLista', async () => {
    fakeFetch({ 'GET /api/pedidos': rotaDeTrintaESete })

    render(<PedidosPage />)

    expect(await screen.findByText('1–10 de 37')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeEnabled()
    for (const texto of ['11–20 de 37', '21–30 de 37', '31–37 de 37']) {
      await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
      expect(await screen.findByText(texto)).toBeInTheDocument()
    }
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeEnabled()
    await userEvent.click(screen.getByRole('button', { name: 'Anterior' }))
    expect(await screen.findByText('21–30 de 37')).toBeInTheDocument()
  })

  it('deveTerAsCincoAbas_eMarcarTodosNoComeco', async () => {
    fakeFetch({ 'GET /api/pedidos': rotaDeTrintaESete })

    render(<PedidosPage />)
    await screen.findByText('1–10 de 37')

    const abas = within(screen.getByRole('group', { name: 'Filtro por status' })).getAllByRole('button')
    expect(abas.map((aba) => aba.textContent)).toEqual([
      'Todos',
      'A validar',
      'A pagar',
      'Concluídos',
      'Cancelados',
    ])
    expect(screen.getByRole('button', { name: 'Todos' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('deveVoltarParaPrimeiraPaginaEManterPainel_quandoTrocarDeAba', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/pedidos': rotaDeTrintaESete,
      'GET /api/pedidos/ped-0-0': { corpo: pedidoResposta({ id: 'ped-0-0', numero: 37 }) },
    })
    render(<PedidosPage />)
    await userEvent.click(await screen.findByText('#37'))
    expect(await screen.findByText('Pedido #37')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    await screen.findByText('11–20 de 37')

    await userEvent.click(screen.getByRole('button', { name: 'Cancelados' }))

    await screen.findByText('1–10 de 37')
    expect(chamadas.at(-1)).toBe('/api/pedidos?pagina=0&status=CANCELADO')
    expect(screen.getByRole('button', { name: 'Cancelados' })).toHaveAttribute('aria-pressed', 'true')
    expect(within(screen.getByRole('complementary', { name: NOME_PAINEL })).getByText('Pedido #37')).toBeInTheDocument()
  })

  it.each([['{Enter}'], [' ']])('deveSelecionarOPedido_quandoTeclar%sNaLinha', async (tecla) => {
    fakeFetch({
      'GET /api/pedidos': { corpo: paginaDePedidos({ pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 })] }) },
      'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
    })
    render(<PedidosPage />)
    const linha = (await screen.findByText('#42')).closest('tr') as HTMLElement

    linha.focus()
    await userEvent.keyboard(tecla)

    const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
    expect(await within(painel).findByText('Pedido #42')).toBeInTheDocument()
    expect(linha).toHaveAttribute('aria-current', 'true')
  })

  it('deveNaoSelecionarOPedido_quandoTeclarOutraTecla', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/pedidos': { corpo: paginaDePedidos({ pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 })] }) },
    })
    render(<PedidosPage />)
    const linha = (await screen.findByText('#42')).closest('tr') as HTMLElement

    linha.focus()
    await userEvent.keyboard('a')

    expect(linha).not.toHaveAttribute('aria-current')
    expect(chamadas).not.toContain('/api/pedidos/ped-1')
  })

  it('deveMostrarConviteEDepoisODetalhe_quandoClicarNaLinha', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/pedidos': { corpo: paginaDePedidos({ pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 })] }) },
      'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
    })
    render(<PedidosPage />)
    const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
    expect(within(painel).getByText('Selecione um pedido para ver os detalhes')).toBeInTheDocument()

    await userEvent.click(await screen.findByText('#42'))

    expect(await within(painel).findByText('Pedido #42')).toBeInTheDocument()
    expect(within(painel).getByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(chamadas).toContain('/api/pedidos/ped-1')
    await userEvent.click(within(painel).getByRole('button', { name: 'Fechar' }))
    expect(within(painel).getByText('Selecione um pedido para ver os detalhes')).toBeInTheDocument()
  })

  it('deveFecharOPainelERecarregarALista_quandoDetalheDevolve404', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/pedidos': { corpo: paginaDePedidos({ pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 })] }) },
      'GET /api/pedidos/ped-1': { status: 404, corpo: { erro: 'Pedido não encontrado.' } },
    })
    render(<PedidosPage />)

    await userEvent.click(await screen.findByText('#42'))

    await waitFor(() => expect(chamadas.filter((url) => url.startsWith('/api/pedidos?'))).toHaveLength(2))
    const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
    expect(within(painel).getByText('Selecione um pedido para ver os detalhes')).toBeInTheDocument()
  })

  it('deveNaoAbrirConexaoSse_quandoMontarAPagina', async () => {
    const fonte = instalarEventSourceFalso()
    fakeFetch({ 'GET /api/pedidos': { corpo: paginaDePedidos() } })

    render(<PedidosPage />)
    await screen.findByText('#42')

    expect(fonte.instancias).toHaveLength(0)
  })

  describe('ações do painel', () => {
    const listaComUmPedido = { corpo: paginaDePedidos({ pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 })] }) }
    const GETS_DA_LISTA = (chamadas: string[]) => chamadas.filter((url) => url.startsWith('/api/pedidos?')).length
    const GETS_DO_DETALHE = (chamadas: string[]) => chamadas.filter((url) => url === '/api/pedidos/ped-1').length

    async function abrirPedido() {
      render(<PedidosPage />)
      await userEvent.click(await screen.findByText('#42'))
      await screen.findByText('Pedido #42')
      return screen.getByRole('complementary', { name: NOME_PAINEL })
    }

    it('deveMostrarOCorpoDaRespostaERecarregarAListaUmaVez_quandoValidarComSucesso', async () => {
      const validado = pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 })
      const { chamadas } = fakeFetch({
        'GET /api/pedidos': listaComUmPedido,
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
        'POST /api/pedidos/ped-1/validar': { corpo: validado },
      })
      const painel = await abrirPedido()

      await userEvent.type(within(painel).getByLabelText('Valor do frete'), '15')
      await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

      expect(await within(painel).findByRole('button', { name: 'Concluir pedido' })).toBeInTheDocument()
      expect(within(painel).getByText('Aguardando pagamento')).toBeInTheDocument()
      expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s174,70/)
      await waitFor(() => expect(GETS_DA_LISTA(chamadas)).toBe(2))
      expect(GETS_DO_DETALHE(chamadas)).toBe(1)
      expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    })

    it('deveMostrarOErroERecarregarDetalheELista_quandoAcaoRetorna409', async () => {
      const { chamadas } = fakeFetch({
        'GET /api/pedidos': listaComUmPedido,
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
        'POST /api/pedidos/ped-1/cancelar': {
          status: 409,
          corpo: { erro: 'Este pedido não está aguardando validação.' },
        },
      })
      const painel = await abrirPedido()

      await userEvent.click(within(painel).getByRole('button', { name: 'Cancelar pedido' }))
      await userEvent.click(within(painel).getByRole('button', { name: 'Confirmar cancelamento' }))

      expect(await within(painel).findByRole('alert')).toHaveTextContent('Este pedido não está aguardando validação.')
      await waitFor(() => expect(GETS_DO_DETALHE(chamadas)).toBe(2))
      await waitFor(() => expect(GETS_DA_LISTA(chamadas)).toBe(2))
    })

    it('deveFecharOPainelERecarregarALista_quandoAcaoRetorna404', async () => {
      const { chamadas } = fakeFetch({
        'GET /api/pedidos': listaComUmPedido,
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }) },
        'POST /api/pedidos/ped-1/concluir': { status: 404, corpo: { erro: 'Pedido não encontrado.' } },
      })
      const painel = await abrirPedido()

      await userEvent.click(within(painel).getByRole('button', { name: 'Concluir pedido' }))

      await waitFor(() =>
        expect(within(painel).getByText('Selecione um pedido para ver os detalhes')).toBeInTheDocument(),
      )
      await waitFor(() => expect(GETS_DA_LISTA(chamadas)).toBe(2))
      expect(GETS_DO_DETALHE(chamadas)).toBe(1)
    })

    it('deveMostrarOErroAbaixoDoFrete_quandoValidarRetorna400', async () => {
      fakeFetch({
        'GET /api/pedidos': listaComUmPedido,
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
        'POST /api/pedidos/ped-1/validar': { status: 400, corpo: { erro: 'Informe o frete.' } },
      })
      const painel = await abrirPedido()

      await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

      expect(await within(painel).findByRole('alert')).toHaveTextContent('Informe o frete.')
      expect(within(painel).getByLabelText('Valor do frete')).toHaveAccessibleDescription('Informe o frete.')
      expect(within(painel).getByText('Aguardando validação')).toBeInTheDocument()
    })

    it('deveManterOPainelDoOutroPedido_quandoAcaoDoAnteriorRetorna404DepoisDeTrocar', async () => {
      let responder404: () => void = () => {}
      const { chamadas } = fakeFetch({
        'GET /api/pedidos': {
          corpo: paginaDePedidos({
            totalPedidos: 2,
            pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 }), pedidoNaLista({ id: 'ped-2', numero: 43 })],
          }),
        },
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }) },
        'GET /api/pedidos/ped-2': { corpo: pedidoResposta({ id: 'ped-2', numero: 43 }) },
        'POST /api/pedidos/ped-1/concluir': () =>
          new Promise<Rota>((resolver) => {
            responder404 = () => resolver({ status: 404, corpo: { erro: 'Pedido não encontrado.' } })
          }),
      })
      const painel = await abrirPedido()
      await userEvent.click(within(painel).getByRole('button', { name: 'Concluir pedido' }))
      await userEvent.click(screen.getByText('#43'))
      await within(painel).findByText('Pedido #43')

      await act(async () => responder404())

      await waitFor(() => expect(GETS_DA_LISTA(chamadas)).toBe(2))
      expect(within(painel).getByText('Pedido #43')).toBeInTheDocument()
    })

    it('deveNaoRecarregarODetalheDoOutroPedido_quandoAcaoDoAnteriorRetorna409DepoisDeTrocar', async () => {
      let responder409: () => void = () => {}
      const { chamadas } = fakeFetch({
        'GET /api/pedidos': {
          corpo: paginaDePedidos({
            totalPedidos: 2,
            pedidos: [pedidoNaLista({ id: 'ped-1', numero: 42 }), pedidoNaLista({ id: 'ped-2', numero: 43 })],
          }),
        },
        'GET /api/pedidos/ped-1': { corpo: pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }) },
        'GET /api/pedidos/ped-2': { corpo: pedidoResposta({ id: 'ped-2', numero: 43 }) },
        'POST /api/pedidos/ped-1/concluir': () =>
          new Promise<Rota>((resolver) => {
            responder409 = () => resolver({ status: 409, corpo: { erro: 'Mudou.' } })
          }),
      })
      const painel = await abrirPedido()
      await userEvent.click(within(painel).getByRole('button', { name: 'Concluir pedido' }))
      await userEvent.click(screen.getByText('#43'))
      await within(painel).findByText('Pedido #43')

      await act(async () => responder409())

      await waitFor(() => expect(GETS_DA_LISTA(chamadas)).toBe(2))
      expect(chamadas.filter((url) => url === '/api/pedidos/ped-2')).toHaveLength(1)
      expect(within(painel).getByText('Pedido #43')).toBeInTheDocument()
    })
  })
})
