import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { carrinhoResposta, conversa, detalheDaConversa, fakeFetch, pedidoResposta } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import type { Conversa } from '../api/tipos'
import { useDetalhe } from './useDetalhe'

const CARD_COM_PEDIDO = conversa({ pedidoId: 'ped-1' })

describe('useDetalhe', () => {
  it('deveBuscarChamadoEPedidoEmParaleloSemCarrinho_quandoCardTemPedidoId', async () => {
    const pedido = pedidoResposta()
    let liberarChamado: () => void = () => {}
    let liberarPedido: () => void = () => {}
    const { chamadas } = fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((resolver) => {
          liberarChamado = () => resolver({ corpo: detalheDaConversa({ pedidoId: 'ped-1' }) })
        }),
      'GET /api/pedidos/ped-1': () =>
        new Promise<Rota>((resolver) => {
          liberarPedido = () => resolver({ corpo: pedido })
        }),
    })

    const { result } = renderHook(() => useDetalhe(CARD_COM_PEDIDO, vi.fn()))

    // as duas saíram antes de qualquer resposta: nada espera o detalhe
    expect(chamadas).toEqual(['/api/conversas/conv-1', '/api/pedidos/ped-1'])
    expect(result.current.chamado).toEqual({ dados: null, erro: false })
    expect(result.current.complemento).toEqual({ dados: null, erro: false })
    await act(async () => {
      liberarPedido()
    })
    await waitFor(() => expect(result.current.complemento.dados).toEqual({ tipo: 'pedido', pedido }))
    expect(result.current.chamado.dados).toBeNull()
    await act(async () => {
      liberarChamado()
    })
    await waitFor(() => expect(result.current.chamado.dados?.motivos).toEqual(['PEDIDO_FINALIZADO']))
  })

  it('deveBuscarChamadoECarrinhoSemPedido_quandoCardSemPedidoId', async () => {
    const carrinho = carrinhoResposta()
    const { chamadas } = fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa() },
      'GET /api/carrinhos': { corpo: carrinho },
    })

    const { result } = renderHook(() => useDetalhe(conversa(), vi.fn()))

    await waitFor(() => expect(result.current.complemento.dados).not.toBeNull())
    expect(chamadas).toEqual(['/api/conversas/conv-1', '/api/carrinhos?clienteId=cli-1'])
    expect(result.current.complemento.dados).toEqual({ tipo: 'carrinho', carrinho })
    expect(result.current.chamado.dados).toEqual(detalheDaConversa())
  })

  it('deveNaoBuscarNada_quandoCardNulo', () => {
    const { chamadas } = fakeFetch({})

    const { result } = renderHook(() => useDetalhe(null, vi.fn()))

    expect(chamadas).toEqual([])
    expect(result.current.chamado).toEqual({ dados: null, erro: false })
    expect(result.current.complemento).toEqual({ dados: null, erro: false })
  })

  it('deveNaoBuscarNada_quandoRecarregarComCardNulo', async () => {
    const { chamadas } = fakeFetch({})
    const { result } = renderHook(() => useDetalhe(null, vi.fn()))

    await act(() => result.current.recarregar())

    expect(chamadas).toEqual([])
    expect(result.current.chamado.erro).toBe(false)
    expect(result.current.complemento.erro).toBe(false)
  })

  it('deveChamarAoNaoEncontrada_quandoChamadoRetorna404', async () => {
    const aoNaoEncontrada = vi.fn()
    fakeFetch({
      'GET /api/conversas/conv-1': { status: 404, corpo: { erro: 'Conversa não encontrada' } },
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })

    const { result } = renderHook(() => useDetalhe(conversa(), aoNaoEncontrada))

    await waitFor(() => expect(aoNaoEncontrada).toHaveBeenCalledTimes(1))
    expect(result.current.chamado).toEqual({ dados: null, erro: false })
  })

  it('deveMarcarErroSoNoChamado_quandoChamadoFalhaComStatusDiferenteDe404', async () => {
    const aoNaoEncontrada = vi.fn()
    fakeFetch({
      'GET /api/conversas/conv-1': { status: 500 },
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })

    const { result } = renderHook(() => useDetalhe(conversa(), aoNaoEncontrada))

    await waitFor(() => expect(result.current.chamado.erro).toBe(true))
    await waitFor(() => expect(result.current.complemento.dados).not.toBeNull())
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.chamado.dados).toBeNull()
    expect(result.current.complemento.erro).toBe(false)
  })

  it('deveMarcarErroSoNoComplemento_quandoPedidoRetorna404', async () => {
    const aoNaoEncontrada = vi.fn()
    fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa({ pedidoId: 'ped-1' }) },
      'GET /api/pedidos/ped-1': { status: 404 },
    })

    const { result } = renderHook(() => useDetalhe(CARD_COM_PEDIDO, aoNaoEncontrada))

    await waitFor(() => expect(result.current.complemento.erro).toBe(true))
    await waitFor(() => expect(result.current.chamado.dados).not.toBeNull())
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.complemento.dados).toBeNull()
    expect(result.current.chamado.erro).toBe(false)
  })

  it('deveMarcarErroEManterDados_quandoSecaoFalhaNaRecarga', async () => {
    let falhar = false
    fakeFetch({
      'GET /api/conversas/conv-1': () => ({
        corpo: detalheDaConversa({ motivos: falhar ? ['FALHA_TECNICA'] : ['PEDIDO_FINALIZADO'] }),
      }),
      'GET /api/pedidos/ped-1': () => (falhar ? { status: 500 } : { corpo: pedidoResposta() }),
    })
    const { result } = renderHook(() => useDetalhe(CARD_COM_PEDIDO, vi.fn()))
    await waitFor(() => expect(result.current.complemento.dados).not.toBeNull())
    await waitFor(() => expect(result.current.chamado.dados).not.toBeNull())
    const pedidoAnterior = result.current.complemento.dados
    falhar = true

    await act(() => result.current.recarregar())

    expect(result.current.complemento.erro).toBe(true)
    expect(result.current.complemento.dados).toBe(pedidoAnterior)
    // cada seção é independente: o chamado que deu certo na recarga entra
    expect(result.current.chamado.erro).toBe(false)
    expect(result.current.chamado.dados?.motivos).toEqual(['FALHA_TECNICA'])
  })

  it('deveLimparErro_quandoRecargaSeguinteDaCerto', async () => {
    let falhar = true
    fakeFetch({
      'GET /api/conversas/conv-1': () => (falhar ? { status: 500 } : { corpo: detalheDaConversa() }),
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result } = renderHook(() => useDetalhe(conversa(), vi.fn()))
    await waitFor(() => expect(result.current.chamado.erro).toBe(true))
    falhar = false

    await act(() => result.current.recarregar())

    expect(result.current.chamado.erro).toBe(false)
    expect(result.current.chamado.dados).not.toBeNull()
  })

  it('deveBuscarOPedidoNovo_quandoCardGanhaPedidoId', async () => {
    const { chamadas } = fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa() },
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
      'GET /api/pedidos/ped-1': { corpo: pedidoResposta() },
    })
    const { result, rerender } = renderHook(({ cartao }) => useDetalhe(cartao, vi.fn()), {
      initialProps: { cartao: conversa() },
    })
    await waitFor(() => expect(result.current.complemento.dados?.tipo).toBe('carrinho'))

    rerender({ cartao: CARD_COM_PEDIDO })

    await waitFor(() => expect(result.current.complemento.dados?.tipo).toBe('pedido'))
    expect(chamadas.filter((c) => c === '/api/conversas/conv-1')).toHaveLength(1)
  })

  it('deveFicarSemDados_quandoOutraConversaAindaCarrega', async () => {
    let liberar: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': { corpo: detalheDaConversa() },
      'GET /api/conversas/conv-2': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ corpo: detalheDaConversa({ conversaId: 'conv-2' }) })
        }),
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result, rerender } = renderHook(({ cartao }) => useDetalhe(cartao, vi.fn()), {
      initialProps: { cartao: conversa() },
    })
    await waitFor(() => expect(result.current.chamado.dados?.conversaId).toBe('conv-1'))

    rerender({ cartao: conversa({ conversaId: 'conv-2', clienteId: 'cli-2' }) })

    expect(result.current.chamado.dados).toBeNull()
    expect(result.current.complemento.dados).toBeNull()
    await act(async () => {
      liberar()
    })
    await waitFor(() => expect(result.current.chamado.dados?.conversaId).toBe('conv-2'))
  })

  it('deveIgnorarFalhaAtrasada_quandoConversaMudaDuranteCarga', async () => {
    let rejeitarAntiga: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((_, falha) => {
          rejeitarAntiga = () => falha(new Error('rede fora'))
        }),
      'GET /api/conversas/conv-2': { corpo: detalheDaConversa({ conversaId: 'conv-2' }) },
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result, rerender } = renderHook(({ cartao }) => useDetalhe(cartao, vi.fn()), {
      initialProps: { cartao: conversa() },
    })
    rerender({ cartao: conversa({ conversaId: 'conv-2', clienteId: 'cli-2' }) })
    await waitFor(() => expect(result.current.chamado.dados?.conversaId).toBe('conv-2'))

    await act(async () => {
      rejeitarAntiga()
    })

    expect(result.current.chamado.erro).toBe(false)
    expect(result.current.chamado.dados?.conversaId).toBe('conv-2')
  })

  it('deveIgnorarRespostaAtrasada_quandoCardVoltaParaNulo', async () => {
    const aoNaoEncontrada = vi.fn()
    let liberar: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 404 })
        }),
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result, rerender } = renderHook(
      ({ cartao }: { cartao: Conversa | null }) => useDetalhe(cartao, aoNaoEncontrada),
      { initialProps: { cartao: conversa() as Conversa | null } },
    )

    rerender({ cartao: null })
    await act(async () => {
      liberar()
    })

    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.chamado).toEqual({ dados: null, erro: false })
  })

  it('deveIgnorar404Atrasado_quandoConversaMudaDuranteCarga', async () => {
    const aoNaoEncontrada = vi.fn()
    let liberarAntiga: () => void = () => {}
    fakeFetch({
      'GET /api/conversas/conv-1': () =>
        new Promise<Rota>((resolver) => {
          liberarAntiga = () => resolver({ status: 404 })
        }),
      'GET /api/conversas/conv-2': { corpo: detalheDaConversa({ conversaId: 'conv-2' }) },
      'GET /api/carrinhos': { corpo: carrinhoResposta() },
    })
    const { result, rerender } = renderHook(({ cartao }) => useDetalhe(cartao, aoNaoEncontrada), {
      initialProps: { cartao: conversa() },
    })
    rerender({ cartao: conversa({ conversaId: 'conv-2', clienteId: 'cli-2' }) })
    await waitFor(() => expect(result.current.chamado.dados?.conversaId).toBe('conv-2'))

    await act(async () => {
      liberarAntiga()
    })

    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.chamado.dados?.conversaId).toBe('conv-2')
  })
})
