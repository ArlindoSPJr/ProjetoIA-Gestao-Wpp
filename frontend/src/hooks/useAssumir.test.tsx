import { act, renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'
import { useAssumir } from './useAssumir'

const ROTA = 'POST /api/conversas/conv-1/assumir'

describe('useAssumir', () => {
  it('deveChamarAposAssumir_quandoPostRetorna204', async () => {
    const aposAssumir = vi.fn()
    const aoNaoEncontrada = vi.fn()
    const { chamadas } = fakeFetch({ [ROTA]: { status: 204 } })
    const { result } = renderHook(() => useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada }))

    await act(() => result.current.assumir())

    expect(chamadas).toEqual(['/api/conversas/conv-1/assumir'])
    expect(aposAssumir).toHaveBeenCalledTimes(1)
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveMostrarErroDoCorpoEChamarAposAssumir_quandoPostRetorna409', async () => {
    const aposAssumir = vi.fn()
    const aoNaoEncontrada = vi.fn()
    fakeFetch({
      [ROTA]: { status: 409, corpo: { erro: 'Esta conversa não está aguardando atendente' } },
    })
    const { result } = renderHook(() => useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada }))

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBe('Esta conversa não está aguardando atendente')
    expect(aposAssumir).toHaveBeenCalledTimes(1)
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
  })

  it('deveMostrarMensagemGenerica_quandoPostRetorna409SemCorpo', async () => {
    const aposAssumir = vi.fn()
    fakeFetch({ [ROTA]: { status: 409 } })
    const { result } = renderHook(() =>
      useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada: vi.fn() }),
    )

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(aposAssumir).toHaveBeenCalledTimes(1)
  })

  it('deveChamarAoNaoEncontrada_quandoPostRetorna404', async () => {
    const aposAssumir = vi.fn()
    const aoNaoEncontrada = vi.fn()
    fakeFetch({ [ROTA]: { status: 404, corpo: { erro: 'Conversa não encontrada' } } })
    const { result } = renderHook(() => useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada }))

    await act(() => result.current.assumir())

    expect(aoNaoEncontrada).toHaveBeenCalledTimes(1)
    expect(aposAssumir).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveMostrarMensagemGenerica_quandoPostFalhaComOutroErro', async () => {
    const aposAssumir = vi.fn()
    const aoNaoEncontrada = vi.fn()
    fakeFetch({ [ROTA]: { status: 500 } })
    const { result } = renderHook(() => useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada }))

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(aposAssumir).not.toHaveBeenCalled()
    expect(aoNaoEncontrada).not.toHaveBeenCalled()
  })

  it('deveMostrarMensagemGenerica_quandoPostFalhaPorRede', async () => {
    const aposAssumir = vi.fn()
    fakeFetch({ [ROTA]: { erro: new Error('rede fora') } })
    const { result } = renderHook(() =>
      useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada: vi.fn() }),
    )

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(aposAssumir).not.toHaveBeenCalled()
  })

  it('deveNaoFazerNada_quandoConversaIdNulo', async () => {
    const aposAssumir = vi.fn()
    const { chamadas } = fakeFetch({})
    const { result } = renderHook(() =>
      useAssumir({ conversaId: null, aposAssumir, aoNaoEncontrada: vi.fn() }),
    )

    await act(() => result.current.assumir())

    expect(chamadas).toEqual([])
    expect(aposAssumir).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveFazerUmSoPost_quandoAssumirChamadoDuasVezesSeguidas', async () => {
    const aposAssumir = vi.fn()
    let liberar: () => void = () => {}
    const { chamadas } = fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 204 })
        }),
    })
    const { result } = renderHook(() =>
      useAssumir({ conversaId: 'conv-1', aposAssumir, aoNaoEncontrada: vi.fn() }),
    )

    let primeira: Promise<void> = Promise.resolve()
    await act(async () => {
      primeira = result.current.assumir()
      await result.current.assumir()
    })
    expect(chamadas).toHaveLength(1)

    await act(async () => {
      liberar()
      await primeira
    })
    expect(aposAssumir).toHaveBeenCalledTimes(1)
  })

  it('deveLiberarNovoPost_quandoPostAnteriorTerminou', async () => {
    const { chamadas } = fakeFetch({ [ROTA]: { status: 204 } })
    const { result } = renderHook(() =>
      useAssumir({ conversaId: 'conv-1', aposAssumir: vi.fn(), aoNaoEncontrada: vi.fn() }),
    )

    await act(() => result.current.assumir())
    await act(() => result.current.assumir())

    expect(chamadas).toHaveLength(2)
  })

  it('deveLimparAviso_quandoNovoAssumirComecaDepoisDeUmErro', async () => {
    let falhar = true
    fakeFetch({
      [ROTA]: () => (falhar ? { status: 409, corpo: { erro: 'Já assumida' } } : { status: 204 }),
    })
    const { result } = renderHook(() =>
      useAssumir({ conversaId: 'conv-1', aposAssumir: vi.fn(), aoNaoEncontrada: vi.fn() }),
    )
    await act(() => result.current.assumir())
    expect(result.current.aviso).toBe('Já assumida')
    falhar = false

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBeNull()
  })

  it('deveLimparAviso_quandoConversaSelecionadaMuda', async () => {
    fakeFetch({ [ROTA]: { status: 409, corpo: { erro: 'Já assumida' } } })
    const { result, rerender } = renderHook(
      ({ id }) => useAssumir({ conversaId: id, aposAssumir: vi.fn(), aoNaoEncontrada: vi.fn() }),
      { initialProps: { id: 'conv-1' } },
    )
    await act(() => result.current.assumir())
    expect(result.current.aviso).toBe('Já assumida')

    rerender({ id: 'conv-2' })

    expect(result.current.aviso).toBeNull()
  })

  it('deveUsarCallbacksMaisRecentes_quandoPropsMudamDuranteOPost', async () => {
    const antigo = vi.fn()
    const novo = vi.fn()
    let liberar: () => void = () => {}
    fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 204 })
        }),
    })
    const { result, rerender } = renderHook(
      ({ apos }) => useAssumir({ conversaId: 'conv-1', aposAssumir: apos, aoNaoEncontrada: vi.fn() }),
      { initialProps: { apos: antigo } },
    )
    let post: Promise<void> = Promise.resolve()
    await act(async () => {
      post = result.current.assumir()
    })
    rerender({ apos: novo })

    await act(async () => {
      liberar()
      await post
    })

    expect(novo).toHaveBeenCalledTimes(1)
    expect(antigo).not.toHaveBeenCalled()
  })
})
