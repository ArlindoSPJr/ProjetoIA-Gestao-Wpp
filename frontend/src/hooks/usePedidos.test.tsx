import { renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { fakeFetch, paginaDePedidos, pedidoNaLista } from '../../test/fakes'
import { usePedidos } from './usePedidos'

describe('usePedidos', () => {
  it('deveTrazerAPaginaDoStatus_quandoRespostaOk', async () => {
    const pagina = paginaDePedidos({ pedidos: [pedidoNaLista({ status: 'CANCELADO' })] })
    const { chamadas } = fakeFetch({ 'GET /api/pedidos': { corpo: pagina } })

    const { result } = renderHook(() => usePedidos('CANCELADO', 1))

    await waitFor(() => expect(result.current.lista.dados).toEqual(pagina))
    expect(chamadas).toEqual(['/api/pedidos?pagina=1&status=CANCELADO'])
    expect(result.current.lista.erro).toBe(false)
  })

  it('deveMarcarErro_quandoCargaFalha', async () => {
    fakeFetch({ 'GET /api/pedidos': { status: 500 } })

    const { result } = renderHook(() => usePedidos(null, 0))

    await waitFor(() => expect(result.current.lista.erro).toBe(true))
    expect(result.current.lista.dados).toBeNull()
  })
})
