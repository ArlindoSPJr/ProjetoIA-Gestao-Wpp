import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAgora } from './useAgora'

const INICIO = new Date('2026-12-15T12:00:00Z')

beforeEach(() => {
  vi.useFakeTimers()
  vi.setSystemTime(INICIO)
})

afterEach(() => {
  vi.useRealTimers()
})

describe('useAgora', () => {
  it('deveAtualizarRelogio_quandoPassaUmMinuto', () => {
    const { result } = renderHook(() => useAgora())
    expect(result.current).toBe(INICIO.getTime())

    act(() => {
      vi.advanceTimersByTime(60_000)
    })

    expect(result.current).toBe(INICIO.getTime() + 60_000)
  })

  it('deveParar_quandoDesmontar', () => {
    const { unmount } = renderHook(() => useAgora())

    unmount()

    expect(vi.getTimerCount()).toBe(0)
  })
})
