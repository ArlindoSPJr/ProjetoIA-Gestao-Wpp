import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch, quadro, conversa, pedido } from '../../test/fakes'
import { ErroApi, buscarConversas, buscarPedidos } from './api'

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
