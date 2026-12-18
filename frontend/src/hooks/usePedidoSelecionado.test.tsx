import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fakeFetch, pedidoResposta } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { usePedidoSelecionado } from './usePedidoSelecionado'

describe('usePedidoSelecionado', () => {
  it('deveMostrarOUltimoSelecionado_quandoRespostaDoAnteriorChegaPorUltimo', async () => {
    const liberar: Record<string, () => void> = {}
    const respostaDe = (id: string) => () =>
      new Promise<Rota>((resolver) => {
        liberar[id] = () => resolver({ corpo: pedidoResposta({ id, numero: id === 'A' ? 1 : 2 }) })
      })
    fakeFetch({ 'GET /api/pedidos/A': respostaDe('A'), 'GET /api/pedidos/B': respostaDe('B') })

    const { result, rerender } = renderHook(({ id }) => usePedidoSelecionado(id, vi.fn()), {
      initialProps: { id: 'A' as string | null },
    })
    rerender({ id: 'B' })
    await act(async () => {
      liberar.B()
    })
    await waitFor(() => expect(result.current.pedido.dados?.numero).toBe(2))
    await act(async () => {
      liberar.A()
    })

    expect(result.current.pedido.dados?.numero).toBe(2)
  })

  it('deveChamarAoNaoEncontradoSemErro_quando404', async () => {
    fakeFetch({ 'GET /api/pedidos/sumiu': { status: 404, corpo: { erro: 'Pedido não encontrado.' } } })
    const aoNaoEncontrado = vi.fn()

    const { result } = renderHook(() => usePedidoSelecionado('sumiu', aoNaoEncontrado))

    await waitFor(() => expect(aoNaoEncontrado).toHaveBeenCalledTimes(1))
    expect(result.current.pedido).toEqual({ dados: null, erro: false })
  })

  it('deveMarcarErro_quandoFalhaNaoEh404', async () => {
    fakeFetch({ 'GET /api/pedidos/ped-1': { status: 500 } })
    const aoNaoEncontrado = vi.fn()

    const { result } = renderHook(() => usePedidoSelecionado('ped-1', aoNaoEncontrado))

    await waitFor(() => expect(result.current.pedido.erro).toBe(true))
    expect(aoNaoEncontrado).not.toHaveBeenCalled()
  })

  it('deveMostrarOCorpoSemNovoGet_quandoSubstituirOPedidoSelecionado', async () => {
    const { chamadas } = fakeFetch({ 'GET /api/pedidos/ped-1': { corpo: pedidoResposta() } })
    const { result } = renderHook(() => usePedidoSelecionado('ped-1', vi.fn()))
    await waitFor(() => expect(result.current.pedido.dados?.status).toBe('AGUARDANDO_VALIDACAO'))

    act(() => {
      result.current.substituir(pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 }))
    })

    expect(result.current.pedido.dados?.status).toBe('AGUARDANDO_PAGAMENTO')
    expect(chamadas).toEqual(['/api/pedidos/ped-1'])
  })

  it('deveIgnorarOCorpo_quandoSubstituirPedidoQueNaoEOSelecionado', async () => {
    fakeFetch({ 'GET /api/pedidos/B': { corpo: pedidoResposta({ id: 'B', numero: 2 }) } })
    const { result } = renderHook(() => usePedidoSelecionado('B', vi.fn()))
    await waitFor(() => expect(result.current.pedido.dados?.numero).toBe(2))

    act(() => {
      result.current.substituir(pedidoResposta({ id: 'A', numero: 1 }))
    })

    expect(result.current.pedido.dados?.numero).toBe(2)
  })

  it('deveDescartarOGetEmAndamento_quandoSubstituirAntesDeEleChegar', async () => {
    let liberar: () => void = () => {}
    fakeFetch({
      'GET /api/pedidos/ped-1': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ corpo: pedidoResposta() })
        }),
    })
    const { result } = renderHook(() => usePedidoSelecionado('ped-1', vi.fn()))

    act(() => {
      result.current.substituir(pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }))
    })
    await act(async () => liberar())

    expect(result.current.pedido.dados?.status).toBe('AGUARDANDO_PAGAMENTO')
  })
})
