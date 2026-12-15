import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { carrinho, conversa, fakeFetch, pedido, quadro } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { useQuadro } from './useQuadro'

describe('useQuadro', () => {
  it('deveJuntarCarrinhoEPedido_quandoConversaTemPedidoId', async () => {
    const comPedido = conversa({ conversaId: 'c1', clienteId: 'cli-1', pedidoId: 'ped-1' })
    const semPedido = conversa({ conversaId: 'c2', clienteId: 'cli-2', pedidoId: null })
    const { chamadas } = fakeFetch({
      'GET /api/conversas': { corpo: quadro({ aguardandoHumano: [comPedido], humano: [semPedido] }) },
      'GET /api/carrinhos': {
        corpo: [carrinho({ clienteId: 'cli-1' }), carrinho({ clienteId: 'cli-2', total: 10 })],
      },
      'GET /api/pedidos': { corpo: [pedido({ id: 'ped-1' })] },
    })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    const { aguardandoHumano, humano, bot } = result.current.quadro!
    expect(aguardandoHumano[0].carrinho?.clienteId).toBe('cli-1')
    expect(aguardandoHumano[0].pedido?.id).toBe('ped-1')
    expect(humano[0].carrinho?.clienteId).toBe('cli-2')
    expect(humano[0].pedido).toBeUndefined()
    expect(bot).toEqual([])
    expect(result.current.erro).toBe(false)
    expect(chamadas).toEqual([
      '/api/conversas',
      '/api/carrinhos?clienteId=cli-1&clienteId=cli-2',
      '/api/pedidos?id=ped-1',
    ])
  })

  it('deveDeduplicarPedidoIds_quandoDuasConversasTemOMesmoPedido', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/conversas': {
        corpo: quadro({
          humano: [
            conversa({ conversaId: 'c1', clienteId: 'cli-1', pedidoId: 'ped-1' }),
            conversa({ conversaId: 'c2', clienteId: 'cli-2', pedidoId: 'ped-1' }),
          ],
        }),
      },
      'GET /api/carrinhos': { corpo: [] },
      'GET /api/pedidos': { corpo: [pedido({ id: 'ped-1' })] },
    })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    expect(chamadas).toContain('/api/pedidos?id=ped-1')
    expect(result.current.quadro!.humano.map((c) => c.pedido?.id)).toEqual(['ped-1', 'ped-1'])
  })

  it('deveNaoChamarPedidos_quandoNenhumaConversaTemPedidoId', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/conversas': { corpo: quadro({ bot: [conversa({ pedidoId: null })] }) },
      'GET /api/carrinhos': { corpo: [carrinho()] },
    })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    expect(chamadas.some((url) => url.startsWith('/api/pedidos'))).toBe(false)
    expect(result.current.erro).toBe(false)
  })

  it('deveNaoChamarCarrinhos_quandoQuadroVazio', async () => {
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo: quadro() } })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    expect(result.current.quadro).toEqual({ aguardandoHumano: [], humano: [], bot: [] })
    expect(chamadas).toEqual(['/api/conversas'])
  })

  it('deveMostrarErroEManterQuadro_quandoCarrinhosFalha', async () => {
    let carrinhosOk = true
    fakeFetch({
      'GET /api/conversas': { corpo: quadro({ humano: [conversa()] }) },
      'GET /api/carrinhos': () => (carrinhosOk ? { corpo: [carrinho()] } : { status: 500 }),
    })
    const { result } = renderHook(() => useQuadro())
    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    const anterior = result.current.quadro
    carrinhosOk = false

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(true)
    expect(result.current.quadro).toBe(anterior)
  })

  it('deveLimparErro_quandoRecargaSeguinteDaCerto', async () => {
    let falhar = true
    fakeFetch({
      'GET /api/conversas': () => (falhar ? { status: 500 } : { corpo: quadro() }),
    })
    const { result } = renderHook(() => useQuadro())
    await waitFor(() => expect(result.current.erro).toBe(true))
    falhar = false

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(false)
    expect(result.current.quadro).not.toBeNull()
  })

  it('deveMostrarErro_quandoConversasRejeita', async () => {
    fakeFetch({ 'GET /api/conversas': { erro: new Error('rede fora') } })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.erro).toBe(true))
    expect(result.current.quadro).toBeNull()
  })

  it('deveIgnorarRespostaAntiga_quandoDuasRecargasSeCruzam', async () => {
    const antigo = quadro({ bot: [conversa({ conversaId: 'antiga', clienteId: 'a' })] })
    const novo = quadro({ bot: [conversa({ conversaId: 'nova', clienteId: 'n' })] })
    const liberar: Array<() => void> = []
    const respostas = [antigo, novo]
    let chamada = 0
    fakeFetch({
      'GET /api/conversas': () => {
        const corpo = respostas[chamada]
        const ordem = chamada
        chamada += 1
        // a primeira chamada (a do mount) só resolve depois da segunda
        return ordem === 0
          ? new Promise((resolver) => liberar.push(() => resolver({ corpo })))
          : { corpo }
      },
      'GET /api/carrinhos': { corpo: [] },
    })
    const { result } = renderHook(() => useQuadro())

    await act(() => result.current.recarregar())
    expect(result.current.quadro?.bot[0].conversaId).toBe('nova')
    await act(async () => {
      liberar[0]()
    })

    expect(result.current.quadro?.bot[0].conversaId).toBe('nova')
  })

  it('deveIgnorarFalhaAntiga_quandoRecargaNovaJaChegou', async () => {
    const novo = quadro({ bot: [conversa({ conversaId: 'nova', clienteId: 'n' })] })
    const rejeitar: Array<() => void> = []
    let chamada = 0
    fakeFetch({
      'GET /api/conversas': () => {
        const ordem = chamada
        chamada += 1
        // a primeira chamada (a do mount) só falha depois que a segunda deu certo
        return ordem === 0
          ? new Promise<Rota>((_, falha) => rejeitar.push(() => falha(new Error('rede fora'))))
          : { corpo: novo }
      },
      'GET /api/carrinhos': { corpo: [] },
    })
    const { result } = renderHook(() => useQuadro())

    await act(() => result.current.recarregar())
    await act(async () => {
      rejeitar[0]()
    })

    expect(result.current.erro).toBe(false)
    expect(result.current.quadro?.bot[0].conversaId).toBe('nova')
  })

  it('deveNaoAtualizarEstado_quandoDesmontarAntesDaResposta', async () => {
    const liberar: Array<() => void> = []
    const { mock } = fakeFetch({
      'GET /api/conversas': () =>
        new Promise((resolver) => liberar.push(() => resolver({ corpo: quadro() }))),
    })
    const { result, unmount } = renderHook(() => useQuadro())
    unmount()

    await act(async () => {
      liberar[0]()
    })

    expect(mock).toHaveBeenCalledTimes(1)
    expect(result.current.quadro).toBeNull()
  })
})
