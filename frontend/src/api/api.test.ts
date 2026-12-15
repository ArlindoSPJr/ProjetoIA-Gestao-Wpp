import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch, quadro, conversa, carrinho, pedido } from '../../test/fakes'
import { ErroApi, buscarCarrinhos, buscarConversas, buscarPedidos } from './api'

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

  it('deveRepetirClienteIdCodificado_quandoVariosClientes', async () => {
    const corpo = [carrinho({ clienteId: 'a b' }), carrinho({ clienteId: 'c/d' })]
    const { chamadas } = fakeFetch({ 'GET /api/carrinhos': { corpo } })

    const resultado = await buscarCarrinhos(['a b', 'c/d'])

    expect(chamadas).toEqual(['/api/carrinhos?clienteId=a%20b&clienteId=c%2Fd'])
    expect(resultado).toEqual(corpo)
  })

  it('deveRepetirIdCodificado_quandoVariosPedidos', async () => {
    const corpo = [pedido({ id: 'a&b' }), pedido({ id: 'c' })]
    const { chamadas } = fakeFetch({ 'GET /api/pedidos': { corpo } })

    const resultado = await buscarPedidos(['a&b', 'c'])

    expect(chamadas).toEqual(['/api/pedidos?id=a%26b&id=c'])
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
})
