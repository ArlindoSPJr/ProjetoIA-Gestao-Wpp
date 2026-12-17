import { act, renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'
import { useAssumir } from './useAssumir'

const ROTA = 'POST /api/conversas/conv-1/assumir'

function opcoes(sobrescritas: Partial<Parameters<typeof useAssumir>[0]> = {}) {
  return {
    conversaId: 'conv-1' as string | null,
    aplicar: vi.fn(),
    desfazer: vi.fn(),
    aposConflito: vi.fn(),
    aoNaoEncontrada: vi.fn(),
    ...sobrescritas,
  }
}

describe('useAssumir', () => {
  it('deveAplicarAntesDoPostENaoFazerMais_quandoPostRetorna204', async () => {
    const o = opcoes()
    let liberar: () => void = () => {}
    const { chamadas } = fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 204 })
        }),
    })
    const { result } = renderHook(() => useAssumir(o))

    let post: Promise<void> = Promise.resolve()
    await act(async () => {
      post = result.current.assumir()
    })
    // o servidor ainda não respondeu e a tela já aplicou a mudança
    expect(o.aplicar).toHaveBeenCalledWith('conv-1')
    expect(chamadas).toEqual(['/api/conversas/conv-1/assumir'])
    await act(async () => {
      liberar()
      await post
    })

    expect(o.desfazer).not.toHaveBeenCalled()
    expect(o.aposConflito).not.toHaveBeenCalled()
    expect(o.aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveDesfazerMostrarErroDoCorpoERecarregar_quandoPostRetorna409', async () => {
    const o = opcoes()
    fakeFetch({
      [ROTA]: { status: 409, corpo: { erro: 'Esta conversa não está aguardando atendente' } },
    })
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(o.desfazer).toHaveBeenCalledWith('conv-1')
    expect(o.aposConflito).toHaveBeenCalledTimes(1)
    expect(o.aoNaoEncontrada).not.toHaveBeenCalled()
    expect(result.current.aviso).toBe('Esta conversa não está aguardando atendente')
  })

  it('deveMostrarMensagemGenerica_quandoPostRetorna409SemCorpo', async () => {
    const o = opcoes()
    fakeFetch({ [ROTA]: { status: 409 } })
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(o.aposConflito).toHaveBeenCalledTimes(1)
  })

  it('deveDesfazerEChamarAoNaoEncontrada_quandoPostRetorna404', async () => {
    const o = opcoes()
    fakeFetch({ [ROTA]: { status: 404, corpo: { erro: 'Conversa não encontrada' } } })
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(o.desfazer).toHaveBeenCalledWith('conv-1')
    expect(o.aoNaoEncontrada).toHaveBeenCalledWith('conv-1')
    expect(o.aposConflito).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveDesfazerEMostrarMensagemGenericaSemRecarregar_quandoPostRetorna5xx', async () => {
    const o = opcoes()
    fakeFetch({ [ROTA]: { status: 500 } })
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(o.desfazer).toHaveBeenCalledTimes(1)
    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(o.aposConflito).not.toHaveBeenCalled()
    expect(o.aoNaoEncontrada).not.toHaveBeenCalled()
  })

  it('deveDesfazerEMostrarMensagemGenericaSemRecarregar_quandoPostFalhaPorRede', async () => {
    const o = opcoes()
    fakeFetch({ [ROTA]: { erro: new Error('rede fora') } })
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(o.desfazer).toHaveBeenCalledTimes(1)
    expect(result.current.aviso).toBe(MENSAGEM_FALHA_CARGA)
    expect(o.aposConflito).not.toHaveBeenCalled()
  })

  it('deveNaoFazerNada_quandoConversaIdNulo', async () => {
    const o = opcoes({ conversaId: null })
    const { chamadas } = fakeFetch({})
    const { result } = renderHook(() => useAssumir(o))

    await act(() => result.current.assumir())

    expect(chamadas).toEqual([])
    expect(o.aplicar).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveFazerUmSoPostEUmaSoMudanca_quandoAssumirChamadoDuasVezesSeguidas', async () => {
    const o = opcoes()
    let liberar: () => void = () => {}
    const { chamadas } = fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 204 })
        }),
    })
    const { result } = renderHook(() => useAssumir(o))

    let primeira: Promise<void> = Promise.resolve()
    await act(async () => {
      primeira = result.current.assumir()
      await result.current.assumir()
    })
    expect(chamadas).toHaveLength(1)
    expect(o.aplicar).toHaveBeenCalledTimes(1)

    await act(async () => {
      liberar()
      await primeira
    })
  })

  it('deveLiberarNovoPost_quandoPostAnteriorTerminou', async () => {
    const { chamadas } = fakeFetch({ [ROTA]: { status: 204 } })
    const { result } = renderHook(() => useAssumir(opcoes()))

    await act(() => result.current.assumir())
    await act(() => result.current.assumir())

    expect(chamadas).toHaveLength(2)
  })

  it('deveLimparAviso_quandoNovoAssumirComecaDepoisDeUmErro', async () => {
    let falhar = true
    fakeFetch({
      [ROTA]: () => (falhar ? { status: 409, corpo: { erro: 'Já assumida' } } : { status: 204 }),
    })
    const { result } = renderHook(() => useAssumir(opcoes()))
    await act(() => result.current.assumir())
    expect(result.current.aviso).toBe('Já assumida')
    falhar = false

    await act(() => result.current.assumir())

    expect(result.current.aviso).toBeNull()
  })

  it('deveLimparAviso_quandoConversaSelecionadaMuda', async () => {
    fakeFetch({ [ROTA]: { status: 409, corpo: { erro: 'Já assumida' } } })
    const { result, rerender } = renderHook(({ id }) => useAssumir(opcoes({ conversaId: id })), {
      initialProps: { id: 'conv-1' },
    })
    await act(() => result.current.assumir())
    expect(result.current.aviso).toBe('Já assumida')

    rerender({ id: 'conv-2' })

    expect(result.current.aviso).toBeNull()
  })

  it('deveUsarCallbacksMaisRecentes_quandoPropsMudamDuranteOPost', async () => {
    const antigo = opcoes()
    const novo = opcoes()
    let liberar: () => void = () => {}
    fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ status: 500 })
        }),
    })
    const { result, rerender } = renderHook(({ o }) => useAssumir(o), { initialProps: { o: antigo } })
    let post: Promise<void> = Promise.resolve()
    await act(async () => {
      post = result.current.assumir()
    })
    rerender({ o: novo })

    await act(async () => {
      liberar()
      await post
    })

    expect(novo.desfazer).toHaveBeenCalledTimes(1)
    expect(antigo.desfazer).not.toHaveBeenCalled()
  })
})
