import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { instalarEventSourceFalso } from '../../test/fakes'
import { ATRASO_REABERTURA_MS, useEventosPainel } from './useEventosPainel'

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

  it('deveEntregarTipoEClienteId_quandoEventoTemCorpo', () => {
    const { aoEvento, fonte } = montar()

    fonte.emitir('NOVA_MENSAGEM', { tipo: 'NOVA_MENSAGEM', empresaId: 'emp-1', clienteId: 'cli-1', chamadoId: null })

    expect(aoEvento).toHaveBeenCalledWith({ tipo: 'NOVA_MENSAGEM', clienteId: 'cli-1' })
  })

  it('deveEntregarTipoEClienteId_quandoChegaChamadoEncerrado', () => {
    const { aoEvento, fonte } = montar()

    fonte.emitir('CHAMADO_ENCERRADO', {
      tipo: 'CHAMADO_ENCERRADO',
      empresaId: 'emp-1',
      clienteId: 'cli-1',
      chamadoId: 'cha-1',
    })

    expect(aoEvento).toHaveBeenCalledWith({ tipo: 'CHAMADO_ENCERRADO', clienteId: 'cli-1' })
  })

  it('deveEntregarClienteIdNulo_quandoEventoSemCorpo', () => {
    const { aoEvento, fonte } = montar()

    fonte.emitir('CHAMADO_ABERTO')

    expect(aoEvento).toHaveBeenCalledWith({ tipo: 'CHAMADO_ABERTO', clienteId: null })
  })

  it.each([
    ['corpo que não é JSON', 'isto não é json'],
    ['JSON sem clienteId', '{"tipo":"NOVA_MENSAGEM"}'],
    ['JSON nulo', 'null'],
  ])('deveEntregarClienteIdNuloEAindaAvisar_quando%s', (_caso, corpo) => {
    const { aoEvento, fonte } = montar()

    fonte.emitirTexto('NOVA_MENSAGEM', corpo)

    expect(aoEvento).toHaveBeenCalledTimes(1)
    expect(aoEvento).toHaveBeenCalledWith({ tipo: 'NOVA_MENSAGEM', clienteId: null })
  })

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

  describe('quando a conexão fecha de vez', () => {
    beforeEach(() => {
      vi.useFakeTimers()
    })

    afterEach(() => {
      vi.useRealTimers()
    })

    it('deveReabrirConexao_quandoErroComConexaoFechada', () => {
      const { aoReconectar, fonte } = montar()

      fonte.falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS)
      })
      const nova = FakeEventSource.instancias[1]
      nova.abrir()

      expect(fonte.fechado).toBe(true)
      expect(nova.url).toBe('/api/conversas/eventos')
      expect(aoReconectar).toHaveBeenCalledTimes(1)
    })

    it('deveNaoReabrirAntesDoAtraso_quandoErroComConexaoFechada', () => {
      const { fonte } = montar()

      fonte.falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS - 1)
      })

      expect(FakeEventSource.instancias).toHaveLength(1)
    })

    it('deveContinuarTentando_quandoNovaConexaoTambemFechaDeVez', () => {
      const { fonte } = montar()

      fonte.falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS)
      })
      FakeEventSource.instancias[1].falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS)
      })

      expect(FakeEventSource.instancias).toHaveLength(3)
    })

    it('deveReligarOsEventos_quandoConexaoReaberta', () => {
      const { aoEvento, fonte } = montar()

      fonte.falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS)
      })
      FakeEventSource.instancias[1].emitir('NOVA_MENSAGEM')

      expect(aoEvento).toHaveBeenCalledTimes(1)
    })

    it('deveManterConexao_quandoErroComReconexaoAutomatica', () => {
      const { fonte } = montar()

      fonte.falhar()
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS * 2)
      })

      expect(FakeEventSource.instancias).toHaveLength(1)
      expect(fonte.fechado).toBe(false)
    })

    it('deveCancelarReaberturaPendente_quandoDesmontar', () => {
      const { fonte, unmount } = montar()

      fonte.falhar(true)
      unmount()
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS * 2)
      })

      expect(FakeEventSource.instancias).toHaveLength(1)
    })

    it('deveFecharConexaoAtual_quandoDesmontarAposReabrir', () => {
      const { fonte, unmount } = montar()

      fonte.falhar(true)
      act(() => {
        vi.advanceTimersByTime(ATRASO_REABERTURA_MS)
      })
      unmount()

      expect(FakeEventSource.instancias[1].fechado).toBe(true)
    })
  })
})
