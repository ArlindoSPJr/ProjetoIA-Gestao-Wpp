import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  carrinhoResposta,
  conversa,
  detalheDaConversa,
  fakeFetch,
  paginaDePedidos,
  paginaDeProdutos,
  pedidoResposta,
  produtoDetalhe,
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
  buscarProduto,
  buscarProdutos,
  cancelarPedido,
  concluirPedido,
  validarPedido,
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

  it('deveEnviarFreteEmJsonEDevolverOPedido_quandoValidar', async () => {
    const corpo = pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 })
    const { mock } = fakeFetch({ 'POST /api/pedidos/ped-1/validar': { corpo } })

    const resultado = await validarPedido('ped-1', 15)

    expect(mock).toHaveBeenCalledWith('/api/pedidos/ped-1/validar', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ frete: 15 }),
    })
    expect(resultado).toEqual(corpo)
  })

  it.each([
    ['cancelar', cancelarPedido],
    ['concluir', concluirPedido],
  ])('devePostarSemCorpoEDevolverOPedido_quando%sPedido', async (acao, funcao) => {
    const corpo = pedidoResposta({ status: 'CANCELADO' })
    const { mock } = fakeFetch({ [`POST /api/pedidos/ped-1/${acao}`]: { corpo } })

    const resultado = await funcao('ped-1')

    expect(mock).toHaveBeenCalledWith(`/api/pedidos/ped-1/${acao}`, { method: 'POST' })
    expect(resultado).toEqual(corpo)
  })

  it('deveBuscarProdutosSoComAPagina_quandoSemFiltros', async () => {
    const corpo = paginaDeProdutos()
    const { chamadas } = fakeFetch({ 'GET /api/produtos': { corpo } })

    const resultado = await buscarProdutos({ busca: '', categoria: 'todas', situacao: null }, 0)

    expect(chamadas).toEqual(['/api/produtos?pagina=0'])
    expect(resultado).toEqual(corpo)
  })

  it('deveEnviarSoOsFiltrosPreenchidos_quandoBuscarProdutosComFiltros', async () => {
    const { chamadas } = fakeFetch({ 'GET /api/produtos': { corpo: paginaDeProdutos() } })

    await buscarProdutos({ busca: '  calça jeans ', categoria: 'sem', situacao: 'ESTOQUE_BAIXO' }, 2)

    const url = new URL(chamadas[0], 'http://x')
    expect(url.searchParams.get('pagina')).toBe('2')
    expect(url.searchParams.get('busca')).toBe('calça jeans')
    expect(url.searchParams.get('categoria')).toBe('sem')
    expect(url.searchParams.get('situacao')).toBe('ESTOQUE_BAIXO')
  })

  it('deveBuscarProdutoPeloId_quandoRespostaOk', async () => {
    const corpo = produtoDetalhe()
    fakeFetch({ 'GET /api/produtos/prod-1': { corpo } })

    expect(await buscarProduto('prod-1')).toEqual(corpo)
  })
})
