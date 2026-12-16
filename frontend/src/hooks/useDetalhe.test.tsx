import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { carrinhoResposta, detalheDaConversa, fakeFetch, pedidoResposta } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { useDetalhe } from './useDetalhe'

describe('useDetalhe', () => {
  it('deveBuscarPedidoENaoCarrinho_quandoConversaTemPedidoId', async () => {
    const pedido = pedidoResposta()
    const { chamadas } = fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa({ pedidoId: 'ped-1' }) },
      'GET /api/pedidos/ped-1': { corpo: pedido },
    })

    const { result } = renderHook(() => useDetalhe('conv-1', vi.fn()))

    await waitFor(() => expect(result.current.detalhe).not.toBeNull())
    expect(chamadas).toEqual(['/api/conversas/conv-1', '/api/pedidos/ped-1'])
    expect(result.current.detalhe?.complemento).toEqual({ tipo: 'pedido', pedido })
    expect(result.current.erro).toBe(false)
  })

  it('deveBuscarCarrinhoENaoPedido_quandoConversaSemPedidoId', async () => {
    const carrinho = carrinhoResposta()
    const { chamadas } = fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa({ pedidoId: null }) },
      'GET /api/carrinhos': { corpo: carrinho },
    })

    const { result } = renderHook(() => useDetalhe('conv-1', vi.fn()))

    await waitFor(() => expect(result.current.detalhe).not.toBeNull())
    expect(chamadas).toEqual(['/api/conversas/conv-1', '/api/carrinhos?clienteId=cli-1'])
    expect(result.current.detalhe?.complemento).toEqual({ tipo: 'carrinho', carrinho })
  })

  it('deveNaoBuscarNada_quandoIdNulo', () => {
    const { chamadas } = fakeFetch({})

    const { result } = renderHook(() => useDetalhe(null, vi.fn()))

    expect(chamadas).toEqual([])
    expect(result.current.detalhe).toBeNull()
    expect(result.current.erro).toBe(false)
  })

  it('deveNaoBuscarNada_quandoRecarregarComIdNulo', async () => {
    const { chamadas } = fakeFetch({})
    const { result } = renderHook(() => useDetalhe(null, vi.fn()))

    await act(() => result.current.recarregar())

    expect(chamadas).toEqual([])
    expect(result.current.erro).toBe(false)
  })

  it('deveChamarAoNaoEncontrada_quandoDetalheRetorna404', async () => {
    const aoNaoEncontrada = vi.fn()
    const { mock } = fakeFetch({
      'GET /api/conversas/conv-1': { status: 404, corpo: { erro: 'Conversa não encontrada' } },
    })

    const { result } = renderHook(() => useDetalhe('conv-1', aoNaoEncontrada))

    await waitFor(() => expect(aoNaoEncontrada).toHaveBeenCalledTimes(1))
    expect(mock).toHaveBeenCalledTimes(1)
    expect(result.current.erro).toBe(false)
    expect(result.current.detalhe).toBeNull()
  })

  it('deveMarcarErro_quandoConversaFalhaComStatusDiferenteDe404', async () => {
    const aoNaoEncontrada = vi.fn()
    fakeFetch({ 'GET /api/conversas/conv-1': { status: 500 } })

    const { result } = renderHook(() => useDetalhe('conv-1', aoNaoEncontrada))

    await waitFor(() => expect(result.current.erro).toBe(true))
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.detalhe).toBeNull()
  })

  it('deveMarcarErro_quandoPedidoRetorna404', async () => {
    const aoNaoEncontrada = vi.fn()
    fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa({ pedidoId: 'ped-1' }) },
      'GET /api/pedidos/ped-1': { status: 404 },
    })

    const { result } = renderHook(() => useDetalhe('conv-1', aoNaoEncontrada))

    await waitFor(() => expect(result.current.erro).toBe(true))
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.detalhe).toBeNull()
  })

  it('deveMarcarErroEManterDetalhe_quandoPedidoFalhaNaRecarga', async () => {
    let falhar = false
    fakeFetch({
      'GET /api/conversas/conv-1': () => ({
        corpo: detalheDaConversa({ pedidoId: 'ped-1', motivos: falhar ? ['FALHA_TECNICA'] : ['PEDIDO_FINALIZADO'] }),
      }),
      'GET /api/pedidos/ped-1': () => (falhar ? { status: 500 } : { corpo: pedidoResposta() }),
    })
    const { result } = renderHook(() => useDetalhe('conv-1', vi.fn()))
    await waitFor(() => expect(result.current.detalhe).not.toBeNull())
    const anterior = result.current.detalhe
    falhar = true

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(true)
    // nada pela metade: a conversa nova (motivos) não entra sem o pedido
    expect(result.current.detalhe).toBe(anterior)
  })

  it('deveLimparErro_quandoRecargaSeguinteDaCerto', async () => {
    let falhar = true
    fakeFetch({
      'GET /api/conversas/conv-1': () => (falhar ? { status: 500 } : { corpo: detalheDaConversa() }),
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result } = renderHook(() => useDetalhe('conv-1', vi.fn()))
    await waitFor(() => expect(result.current.erro).toBe(true))
    falhar = false

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(false)
    expect(result.current.detalhe).not.toBeNull()
  })

  it('deveFicarSemDetalhe_quandoOutraConversaAindaCarrega', async () => {
    let liberar: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa() },
      'GET /api/conversas/conv-2': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ corpo: detalheDaConversa({ conversaId: 'conv-2', clienteId: 'cli-2' }) })
        }),
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result, rerender } = renderHook(({ id }) => useDetalhe(id, vi.fn()), {
      initialProps: { id: 'conv-1' },
    })
    await waitFor(() => expect(result.current.detalhe?.conversa.conversaId).toBe('conv-1'))

    rerender({ id: 'conv-2' })

    expect(result.current.detalhe).toBeNull()
    await act(async () => {
      liberar()
    })
    await waitFor(() => expect(result.current.detalhe?.conversa.conversaId).toBe('conv-2'))
  })

  it('deveIgnorarFalhaAtrasada_quandoConversaMudaDuranteCarga', async () => {
    let rejeitarAntiga: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((_, falha) => {
          rejeitarAntiga = () => falha(new Error('rede fora'))
        }),
      'GET /api/conversas/conv-2': {
        corpo: detalheDaConversa({ conversaId: 'conv-2', clienteId: 'cli-2' }),
      },
      'GET /api/carrinhos': { corpo: carrinhoResposta({ clienteId: 'cli-2' }) },
    })
    const { result, rerender } = renderHook(({ id }) => useDetalhe(id, vi.fn()), {
      initialProps: { id: 'conv-1' },
    })
    rerender({ id: 'conv-2' })
    await waitFor(() => expect(result.current.detalhe?.conversa.conversaId).toBe('conv-2'))

    await act(async () => {
      rejeitarAntiga()
    })

    expect(result.current.erro).toBe(false)
    expect(result.current.detalhe?.conversa.conversaId).toBe('conv-2')
  })

  it('deveIgnorarRespostaAtrasada_quandoIdVoltaParaNulo', async () => {
    const aoNaoEncontrada = vi.fn()
    let liberar: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 404 })
        }),
    })
    const { result, rerender } = renderHook(
      ({ id }: { id: string | null }) => useDetalhe(id, aoNaoEncontrada),
      { initialProps: { id: 'conv-1' as string | null } },
    )

    rerender({ id: null })
    await act(async () => {
      liberar()
    })

    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.erro).toBe(false)
    expect(result.current.detalhe).toBeNull()
  })

  it('deveIgnorarRespostaAtrasada_quandoConversaMudaDuranteCarga', async () => {
    const aoNaoEncontrada = vi.fn()
    let liberarAntiga: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((resolver) => {
          liberarAntiga = () => resolver({ status: 404 })
        }),
      'GET /api/conversas/conv-2': {
        corpo: detalheDaConversa({ conversaId: 'conv-2', clienteId: 'cli-2' }),
      },
      'GET /api/carrinhos': { corpo: carrinhoResposta({ clienteId: 'cli-2' }) },
    })
    const { result, rerender } = renderHook(({ id }) => useDetalhe(id, aoNaoEncontrada), {
      initialProps: { id: 'conv-1' },
    })
    rerender({ id: 'conv-2' })
    await waitFor(() => expect(result.current.detalhe?.conversa.conversaId).toBe('conv-2'))

    await act(async () => {
      liberarAntiga()
    })

    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.detalhe?.conversa.conversaId).toBe('conv-2')
  })
})
