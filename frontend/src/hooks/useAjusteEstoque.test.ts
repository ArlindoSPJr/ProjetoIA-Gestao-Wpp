import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fakeFetch, produtoDetalhe } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import type { AjusteEstoque } from '../api/tipos'
import { MENSAGEM_FALHA_AJUSTE_ESTOQUE } from '../dominio/mensagens'
import { useAjusteEstoque } from './useAjusteEstoque'

const AJUSTES: AjusteEstoque[] = [{ varianteId: 'var-1', estoqueAnterior: 12, estoqueNovo: 20 }]
const ROTA = 'PUT /api/produtos/prod-1/estoque'

function montar(produtoId: string | null = 'prod-1') {
  const aoSucesso = vi.fn()
  const aoConflito = vi.fn()
  const aoNaoEncontrado = vi.fn()
  const hook = renderHook(
    ({ id }) => useAjusteEstoque({ produtoId: id, aoSucesso, aoConflito, aoNaoEncontrado }),
    { initialProps: { id: produtoId } },
  )
  return { aoSucesso, aoConflito, aoNaoEncontrado, ...hook }
}

describe('useAjusteEstoque', () => {
  it('T70 deveEnviarSoOsAjustesEEntregarODetalhe_quandoSucesso', async () => {
    const corpo = produtoDetalhe({ versao: 3 })
    const { mock } = fakeFetch({ [ROTA]: { corpo } })
    const { result, aoSucesso, aoConflito, aoNaoEncontrado } = montar()

    let salvou = false
    await act(async () => {
      salvou = await result.current.executar(AJUSTES)
    })

    expect(mock.mock.calls[0][0]).toBe('/api/produtos/prod-1/estoque')
    expect(mock.mock.calls[0][1]?.method).toBe('PUT')
    expect(mock.mock.calls[0][1]?.body).toBe(JSON.stringify(AJUSTES))
    expect(salvou).toBe(true)
    expect(aoSucesso).toHaveBeenCalledWith(corpo)
    expect(aoConflito).not.toHaveBeenCalled()
    expect(aoNaoEncontrado).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
    expect(result.current.emAndamento).toBe(false)
  })

  it('T70 deveMostrarOErroEPedirRecarga_quando409', async () => {
    fakeFetch({ [ROTA]: { status: 409, corpo: { erro: 'O estoque de Preta · M mudou enquanto você editava (agora 13).' } } })
    const { result, aoSucesso, aoConflito } = montar()

    let salvou = true
    await act(async () => {
      salvou = await result.current.executar(AJUSTES)
    })

    expect(salvou).toBe(false)
    expect(result.current.aviso).toBe('O estoque de Preta · M mudou enquanto você editava (agora 13).')
    expect(aoConflito).toHaveBeenCalledWith('prod-1')
    expect(aoSucesso).not.toHaveBeenCalled()
  })

  it('deveChamarAoNaoEncontradoComOId_quando404', async () => {
    fakeFetch({ [ROTA]: { status: 404, corpo: { erro: 'Produto não encontrado.' } } })
    const { result, aoNaoEncontrado, aoSucesso } = montar()

    await act(() => result.current.executar(AJUSTES))

    expect(aoNaoEncontrado).toHaveBeenCalledWith('prod-1')
    expect(aoSucesso).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveMostrarOErroDoCorpoSemRecarregar_quando400', async () => {
    fakeFetch({ [ROTA]: { status: 400, corpo: { erro: 'O estoque deve ficar entre 0 e 99999.' } } })
    const { result, aoConflito } = montar()

    await act(() => result.current.executar(AJUSTES))

    expect(result.current.aviso).toBe('O estoque deve ficar entre 0 e 99999.')
    expect(aoConflito).not.toHaveBeenCalled()
  })

  it('deveMostrarMensagemGenerica_quandoFalhaSemCorpoOuDeRede', async () => {
    fakeFetch({ [ROTA]: { status: 500 } })
    const { result } = montar()
    await act(() => result.current.executar(AJUSTES))
    expect(result.current.aviso).toBe(MENSAGEM_FALHA_AJUSTE_ESTOQUE)

    fakeFetch({ [ROTA]: { erro: new Error('rede') } })
    await act(() => result.current.executar(AJUSTES))
    expect(result.current.aviso).toBe(MENSAGEM_FALHA_AJUSTE_ESTOQUE)
  })

  it('deveFazerUmSoPutEBloquear_quandoClicarDuasVezesComPutPendente', async () => {
    let liberar: () => void = () => {}
    const { mock } = fakeFetch({
      [ROTA]: () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ corpo: produtoDetalhe() })
        }),
    })
    const { result, aoSucesso } = montar()

    act(() => {
      void result.current.executar(AJUSTES)
      void result.current.executar(AJUSTES)
    })

    expect(mock).toHaveBeenCalledTimes(1)
    expect(result.current.emAndamento).toBe(true)
    await act(async () => liberar())
    await waitFor(() => expect(result.current.emAndamento).toBe(false))
    expect(aoSucesso).toHaveBeenCalledTimes(1)
  })

  it('deveLimparOAviso_quandoNovaTentativaComecaOuQuandoLimpar', async () => {
    fakeFetch({ [ROTA]: { erro: new Error('rede') } })
    const { result } = montar()
    await act(() => result.current.executar(AJUSTES))
    expect(result.current.aviso).not.toBeNull()

    act(() => result.current.limpar())

    expect(result.current.aviso).toBeNull()
  })

  it('deveEsconderOAviso_quandoOutroProdutoEstaSelecionado', async () => {
    fakeFetch({ [ROTA]: { erro: new Error('rede') } })
    const { result, rerender } = montar('prod-1')
    await act(() => result.current.executar(AJUSTES))
    expect(result.current.aviso).not.toBeNull()

    rerender({ id: 'prod-2' })
    expect(result.current.aviso).toBeNull()

    rerender({ id: 'prod-1' })
    expect(result.current.aviso).toBeNull()
  })

  it('deveNaoEnviar_quandoNenhumProdutoSelecionado', async () => {
    const { mock } = fakeFetch({})
    const { result } = montar(null)

    let salvou = true
    await act(async () => {
      salvou = await result.current.executar(AJUSTES)
    })

    expect(salvou).toBe(false)
    expect(mock).not.toHaveBeenCalled()
  })
})
