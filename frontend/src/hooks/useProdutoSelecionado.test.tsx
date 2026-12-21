import { renderHook, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../../test/fakes'
import { useProdutoSelecionado } from './useProdutoSelecionado'

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('useProdutoSelecionado', () => {
  it('deveMarcarErroSemChamarOCallback_quandoACargaFalhaComOutroStatusQue404', async () => {
    fakeFetch({ 'GET /api/produtos/prod-1': { status: 500 } })
    const aoNaoEncontrado = vi.fn()

    const { result } = renderHook(() => useProdutoSelecionado('prod-1', aoNaoEncontrado))

    await waitFor(() => expect(result.current.produto.erro).toBe(true))
    expect(aoNaoEncontrado).not.toHaveBeenCalled()
  })

  it('deveNaoBuscarNada_quandoNenhumProdutoSelecionado', () => {
    const { mock } = fakeFetch({})

    const { result } = renderHook(() => useProdutoSelecionado(null, vi.fn()))

    expect(result.current.produto).toEqual({ dados: null, erro: false })
    expect(mock).not.toHaveBeenCalled()
  })
})
