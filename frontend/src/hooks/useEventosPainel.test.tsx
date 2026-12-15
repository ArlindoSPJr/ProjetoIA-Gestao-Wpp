import { renderHook } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { instalarEventSourceFalso } from '../../test/fakes'
import { useEventosPainel } from './useEventosPainel'

let FakeEventSource: ReturnType<typeof instalarEventSourceFalso>

beforeEach(() => {
  FakeEventSource = instalarEventSourceFalso()
})

function montar() {
  const aoEvento = vi.fn()
  const aoReconectar = vi.fn()
  const hook = renderHook(() => useEventosPainel({ aoEvento, aoReconectar }))
  return { aoEvento, aoReconectar, fonte: FakeEventSource.instancias[0], ...hook }
}

describe('useEventosPainel', () => {
  it('deveAbrirConexaoNaUrlDosEventos_quandoMontar', () => {
    const { fonte } = montar()

    expect(FakeEventSource.instancias).toHaveLength(1)
    expect(fonte.url).toBe('/api/conversas/eventos')
  })

  it.each(['CHAMADO_ABERTO', 'CHAMADO_ATUALIZADO', 'NOVA_MENSAGEM', 'CONVERSA_ASSUMIDA'])(
    'deveChamarAoEvento_quandoChegaEventoNomeado_%s',
    (tipo) => {
      const { aoEvento, fonte } = montar()

      fonte.emitir(tipo)

      expect(aoEvento).toHaveBeenCalledTimes(1)
    },
  )

  it('deveChamarAoEvento_quandoChegaMessage', () => {
    const { aoEvento, fonte } = montar()

    fonte.emitir('message')

    expect(aoEvento).toHaveBeenCalledTimes(1)
  })

  it('deveChamarAoReconectar_quandoOpenDepoisDeError', () => {
    const { aoReconectar, fonte } = montar()

    fonte.abrir()
    fonte.falhar()
    fonte.abrir()

    expect(aoReconectar).toHaveBeenCalledTimes(1)
  })

  it('deveNaoChamarAoReconectar_quandoPrimeiroOpen', () => {
    const { aoReconectar, fonte } = montar()

    fonte.abrir()

    expect(aoReconectar).not.toHaveBeenCalled()
  })

  it('deveNaoChamarAoReconectarDeNovo_quandoSegundoOpenSemNovaQueda', () => {
    const { aoReconectar, fonte } = montar()

    fonte.falhar()
    fonte.abrir()
    fonte.abrir()

    expect(aoReconectar).toHaveBeenCalledTimes(1)
  })

  it('deveFecharConexao_quandoDesmontar', () => {
    const { fonte, unmount } = montar()

    unmount()

    expect(fonte.fechado).toBe(true)
  })

  it('deveUsarCallbackNovoSemReabrir_quandoCallbackMuda', () => {
    const primeiro = vi.fn()
    const segundo = vi.fn()
    const { rerender } = renderHook(
      ({ aoEvento }) => useEventosPainel({ aoEvento, aoReconectar: vi.fn() }),
      { initialProps: { aoEvento: primeiro } },
    )

    rerender({ aoEvento: segundo })
    FakeEventSource.instancias[0].emitir('NOVA_MENSAGEM')

    expect(FakeEventSource.instancias).toHaveLength(1)
    expect(primeiro).not.toHaveBeenCalled()
    expect(segundo).toHaveBeenCalledTimes(1)
  })
})
