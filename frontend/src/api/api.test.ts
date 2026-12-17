import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  carrinhoResposta,
  conversa,
  detalheDaConversa,
  fakeFetch,
  paginaDePedidos,
  pedidoResposta,
  quadro,
} from '../../test/fakes'
import {
  ErroApi,
  assumir,
  buscarCarrinho,
  buscarConversa,
  buscarConversas,
  buscarPedido,
  buscarPedidos,
} from './api'

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('api', () => {
  it('deveBuscarConversas_quandoRespostaOk', async () => {
    const corpo = quadro({ aguardandoHumano: [conversa()] })
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo } })

    const resultado = await buscarConversas()

    expect(chamadas).toEqual(['/api/conversas'])
    expect(resultado).toEqual(corpo)
  })

  it('deveLancarErroApiComStatus_quandoRespostaNaoOk', async () => {
    fakeFetch({ 'GET /api/conversas': { status: 500 } })

    const falha = await buscarConversas().catch((e: unknown) => e)

    expect(falha).toBeInstanceOf(ErroApi)
    expect((falha as ErroApi).status).toBe(500)
  })

  it('devePropagarErroDoFetch_quandoRedeCaida', async () => {
    const rede = new TypeError('rede')
    fakeFetch({ 'GET /api/conversas': { erro: rede } })

    await expect(buscarConversas()).rejects.toBe(rede)
  })

  it('deveBuscarConversaPeloId_quandoRespostaOk', async () => {
    const corpo = detalheDaConversa()
    const { chamadas } = fakeFetch({ 'GET /api/conversas/conv-1': { corpo } })

    const resultado = await buscarConversa('conv-1')

    expect(chamadas).toEqual(['/api/conversas/conv-1'])
    expect(resultado).toEqual(corpo)
  })

  it('deveBuscarPedidoPeloId_quandoRespostaOk', async () => {
    const corpo = pedidoResposta()
    const { chamadas } = fakeFetch({ 'GET /api/pedidos/ped-1': { corpo } })

    const resultado = await buscarPedido('ped-1')

    expect(chamadas).toEqual(['/api/pedidos/ped-1'])
    expect(resultado).toEqual(corpo)
  })

  it('deveBuscarCarrinhoDoCliente_quandoRespostaOk', async () => {
    const corpo = carrinhoResposta()
    const { chamadas } = fakeFetch({ 'GET /api/carrinhos': { corpo } })

    const resultado = await buscarCarrinho('cli-1')

    expect(chamadas).toEqual(['/api/carrinhos?clienteId=cli-1'])
    expect(resultado).toEqual(corpo)
  })

  it('deveResolverSemCorpo_quandoAssumirRetorna204', async () => {
    const { mock } = fakeFetch({ 'POST /api/conversas/conv-1/assumir': { status: 204 } })

    await expect(assumir('conv-1')).resolves.toBeUndefined()

    expect(mock).toHaveBeenCalledWith('/api/conversas/conv-1/assumir', { method: 'POST' })
  })

  it('deveLancarErroApiComMensagemDoCorpo_quandoAssumirRetorna409', async () => {
    fakeFetch({
      'POST /api/conversas/conv-1/assumir': {
        status: 409,
        corpo: { erro: 'Esta conversa não está aguardando atendente' },
      },
    })

    const falha = await assumir('conv-1').catch((e: unknown) => e)

    expect(falha).toBeInstanceOf(ErroApi)
    expect((falha as ErroApi).status).toBe(409)
    expect((falha as ErroApi).erro).toBe('Esta conversa não está aguardando atendente')
  })

  it('deveLancarErroApiSemMensagem_quandoCorpoDeErroNaoEJson', async () => {
    fakeFetch({ 'GET /api/conversas/conv-1': { status: 500 } })

    const falha = await buscarConversa('conv-1').catch((e: unknown) => e)

    expect(falha).toBeInstanceOf(ErroApi)
    expect((falha as ErroApi).erro).toBeNull()
  })

  it.each([
    ['corpo JSON nulo', null],
    ['corpo JSON sem campo erro textual', { erro: 42 }],
  ])('deveLancarErroApiSemMensagem_quandoJsonNaoTemErroTextual (%s)', async (_nome, corpo) => {
    fakeFetch({ 'GET /api/pedidos/ped-1': { status: 404, corpo } })

    const falha = await buscarPedido('ped-1').catch((e: unknown) => e)

    expect(falha).toBeInstanceOf(ErroApi)
    expect((falha as ErroApi).status).toBe(404)
    expect((falha as ErroApi).erro).toBeNull()
  })

  it('deveBuscarPedidosSemStatus_quandoFiltroTodos', async () => {
    const corpo = paginaDePedidos()
    const { chamadas } = fakeFetch({ 'GET /api/pedidos': { corpo } })

    const resultado = await buscarPedidos(null, 0)

    expect(chamadas).toEqual(['/api/pedidos?pagina=0'])
    expect(resultado).toEqual(corpo)
  })

  it('deveBuscarPedidosComStatusEPagina_quandoFiltroEscolhido', async () => {
    const { chamadas } = fakeFetch({ 'GET /api/pedidos': { corpo: paginaDePedidos() } })

    await buscarPedidos('CANCELADO', 2)

    expect(chamadas).toEqual(['/api/pedidos?pagina=2&status=CANCELADO'])
  })
})
