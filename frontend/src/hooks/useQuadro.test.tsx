import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { conversa, fakeFetch, quadro } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { useQuadro } from './useQuadro'

describe('useQuadro', () => {
  it('deveTrazerSoAsConversas_quandoConversaTemPedidoId', async () => {
    const comPedido = conversa({ conversaId: 'c1', clienteId: 'cli-1', pedidoId: 'ped-1' })
    const semPedido = conversa({ conversaId: 'c2', clienteId: 'cli-2', pedidoId: null })
    const corpo = quadro({ aguardandoHumano: [comPedido], humano: [semPedido] })
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo } })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    expect(result.current.quadro).toEqual(corpo)
    expect(result.current.erro).toBe(false)
    // pedido e carrinho só vêm no detalhe (#93): o quadro faz uma chamada só
    expect(chamadas).toEqual(['/api/conversas'])
  })

  it('deveMostrarErroEManterQuadro_quandoRecargaFalha', async () => {
    let falhar = false
    fakeFetch({
      'GET /api/conversas': () =>
        falhar ? { status: 500 } : { corpo: quadro({ humano: [conversa({ estado: 'HUMANO' })] }) },
    })
    const { result } = renderHook(() => useQuadro())
    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    const anterior = result.current.quadro
    falhar = true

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
    })
    const { result } = renderHook(() => useQuadro())

    await act(() => result.current.recarregar())
    await act(async () => {
      rejeitar[0]()
    })

    expect(result.current.erro).toBe(false)
    expect(result.current.quadro?.bot[0].conversaId).toBe('nova')
  })
})
