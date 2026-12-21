import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useValorAtrasado } from './useValorAtrasado'

beforeEach(() => {
  vi.useFakeTimers()
})

afterEach(() => {
  vi.useRealTimers()
})

describe('useValorAtrasado', () => {
  it('deveMudarSoDepoisDaEspera_quandoOValorMuda', () => {
    const { result, rerender } = renderHook(({ valor }) => useValorAtrasado(valor, 300), {
      initialProps: { valor: 'a' },
    })

    rerender({ valor: 'ab' })
    act(() => {
      vi.advanceTimersByTime(299)
    })
    expect(result.current).toBe('a')

    act(() => {
      vi.advanceTimersByTime(1)
    })
    expect(result.current).toBe('ab')
  })

  it('deveDescartarOValorIntermediario_quandoMudaDeNovoAntesDaEspera', () => {
    const { result, rerender } = renderHook(({ valor }) => useValorAtrasado(valor, 300), {
      initialProps: { valor: 'a' },
    })

    rerender({ valor: 'ab' })
    act(() => {
      vi.advanceTimersByTime(200)
    })
    rerender({ valor: 'abc' })
    act(() => {
      vi.advanceTimersByTime(299)
    })
    expect(result.current).toBe('a')

    act(() => {
      vi.advanceTimersByTime(1)
    })
    expect(result.current).toBe('abc')
  })
})
