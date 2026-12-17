import { renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { fakeFetch } from '../../test/fakes'
import { usePedidos } from './usePedidos'

describe('usePedidos', () => {
  it('deveMarcarErro_quandoCargaFalha', async () => {
    fakeFetch({ 'GET /api/pedidos': { status: 500 } })

    const { result } = renderHook(() => usePedidos(null, 0))

    await waitFor(() => expect(result.current.lista.erro).toBe(true))
    expect(result.current.lista.dados).toBeNull()
  })
})
