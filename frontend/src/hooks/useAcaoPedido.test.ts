import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fakeFetch, pedidoResposta } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { MENSAGEM_FALHA_ACAO_PEDIDO } from '../dominio/mensagens'
import { useAcaoPedido } from './useAcaoPedido'

function montar(pedidoId: string | null = 'ped-1') {
  const aoSucesso = vi.fn()
  const aoConflito = vi.fn()
  const aoNaoEncontrado = vi.fn()
  const hook = renderHook(
    ({ id }) => useAcaoPedido({ pedidoId: id, aoSucesso, aoConflito, aoNaoEncontrado }),
    { initialProps: { id: pedidoId } },
  )
  return { aoSucesso, aoConflito, aoNaoEncontrado, ...hook }
}

describe('useAcaoPedido', () => {
  it('deveEntregarOCorpoDaResposta_quandoCancelarComSucesso', async () => {
    const corpo = pedidoResposta({ status: 'CANCELADO' })
    const { mock } = fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { corpo } })
    const { result, aoSucesso, aoConflito, aoNaoEncontrado } = montar()

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(mock).toHaveBeenCalledTimes(1)
    expect(aoSucesso).toHaveBeenCalledWith(corpo)
    expect(aoConflito).not.toHaveBeenCalled()
    expect(aoNaoEncontrado).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
    expect(result.current.erroFrete).toBeNull()
    expect(result.current.emAndamento).toBe(false)
  })

  it('deveEnviarOFrete_quandoValidar', async () => {
    const { mock } = fakeFetch({ 'POST /api/pedidos/ped-1/validar': { corpo: pedidoResposta() } })
    const { result, aoSucesso } = montar()

    await act(() => result.current.executar({ tipo: 'validar', frete: 15 }))

    expect(mock.mock.calls[0][1]?.body).toBe('{"frete":15}')
    expect(aoSucesso).toHaveBeenCalledTimes(1)
  })

  it('devePostarEmConcluir_quandoConcluir', async () => {
    const { mock } = fakeFetch({ 'POST /api/pedidos/ped-1/concluir': { corpo: pedidoResposta() } })
    const { result, aoSucesso } = montar()

    await act(() => result.current.executar({ tipo: 'concluir' }))

    expect(mock.mock.calls[0][0]).toBe('/api/pedidos/ped-1/concluir')
    expect(aoSucesso).toHaveBeenCalledTimes(1)
  })

  it('deveMostrarOErroEPedirRecargaDoDetalheEDaLista_quando409', async () => {
    fakeFetch({
      'POST /api/pedidos/ped-1/cancelar': {
        status: 409,
        corpo: { erro: 'Este pedido não está aguardando validação.' },
      },
    })
    const { result, aoSucesso, aoConflito } = montar()

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(result.current.aviso).toBe('Este pedido não está aguardando validação.')
    expect(aoConflito).toHaveBeenCalledWith('ped-1')
    expect(aoSucesso).not.toHaveBeenCalled()
    expect(result.current.emAndamento).toBe(false)
  })

  it('deveChamarAoNaoEncontradoComOId_quando404', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/concluir': { status: 404, corpo: { erro: 'Pedido não encontrado.' } } })
    const { result, aoNaoEncontrado, aoSucesso } = montar()

    await act(() => result.current.executar({ tipo: 'concluir' }))

    expect(aoNaoEncontrado).toHaveBeenCalledWith('ped-1')
    expect(aoSucesso).not.toHaveBeenCalled()
    expect(result.current.aviso).toBeNull()
  })

  it('deveMostrarOErroNoCampoDeFrete_quandoValidarRetorna400', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/validar': { status: 400, corpo: { erro: 'Informe o frete.' } } })
    const { result, aoSucesso, aoConflito } = montar()

    await act(() => result.current.executar({ tipo: 'validar', frete: null }))

    expect(result.current.erroFrete).toBe('Informe o frete.')
    expect(result.current.aviso).toBeNull()
    expect(aoSucesso).not.toHaveBeenCalled()
    expect(aoConflito).not.toHaveBeenCalled()
  })

  it('deveMostrarMensagemGenericaNoCampo_quandoValidarRetorna400SemCorpo', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/validar': { status: 400 } })
    const { result } = montar()

    await act(() => result.current.executar({ tipo: 'validar', frete: -1 }))

    expect(result.current.erroFrete).toBe(MENSAGEM_FALHA_ACAO_PEDIDO)
  })

  it('deveMostrarOAvisoGenericoESemErroNoCampo_quandoValidarRetorna500', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/validar': { status: 500 } })
    const { result, aoConflito } = montar()

    await act(() => result.current.executar({ tipo: 'validar', frete: 15 }))

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_ACAO_PEDIDO)
    expect(result.current.erroFrete).toBeNull()
    expect(aoConflito).not.toHaveBeenCalled()
  })

  it('deveMostrarOErroGeral_quandoCancelarRetorna400', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { status: 400, corpo: { erro: 'Pedido inválido.' } } })
    const { result } = montar()

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(result.current.aviso).toBe('Pedido inválido.')
    expect(result.current.erroFrete).toBeNull()
  })

  it('deveMostrarMensagemGenericaSemRecarregar_quandoFalhaDeRede', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { erro: new Error('rede') } })
    const { result, aoConflito, aoNaoEncontrado } = montar()

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(result.current.aviso).toBe(MENSAGEM_FALHA_ACAO_PEDIDO)
    expect(aoConflito).not.toHaveBeenCalled()
    expect(aoNaoEncontrado).not.toHaveBeenCalled()
  })

  it('deveFazerUmSoPostEBloquear_quandoClicarDuasVezesComPostPendente', async () => {
    let liberar: () => void = () => {}
    const { mock } = fakeFetch({
      'POST /api/pedidos/ped-1/cancelar': () =>
        new Promise<Rota>((resolver) => {
          liberar = () => resolver({ corpo: pedidoResposta({ status: 'CANCELADO' }) })
        }),
    })
    const { result, aoSucesso } = montar()

    act(() => {
      void result.current.executar({ tipo: 'cancelar' })
      void result.current.executar({ tipo: 'cancelar' })
    })

    expect(mock).toHaveBeenCalledTimes(1)
    expect(result.current.emAndamento).toBe(true)
    await act(async () => liberar())
    await waitFor(() => expect(result.current.emAndamento).toBe(false))
    expect(aoSucesso).toHaveBeenCalledTimes(1)
  })

  it('deveLimparOErroAnterior_quandoNovaAcaoComeca', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { erro: new Error('rede') } })
    const { result } = montar()
    await act(() => result.current.executar({ tipo: 'cancelar' }))
    expect(result.current.aviso).not.toBeNull()
    fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { corpo: pedidoResposta({ status: 'CANCELADO' }) } })

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(result.current.aviso).toBeNull()
  })

  it('deveEsconderOAviso_quandoOutroPedidoEstaSelecionado', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/cancelar': { erro: new Error('rede') } })
    const { result, rerender } = montar('ped-1')
    await act(() => result.current.executar({ tipo: 'cancelar' }))

    rerender({ id: 'ped-2' })

    expect(result.current.aviso).toBeNull()
  })

  it('deveNaoVoltarOAvisoAntigo_quandoReabrirOMesmoPedido', async () => {
    fakeFetch({ 'POST /api/pedidos/ped-1/validar': { status: 400, corpo: { erro: 'Informe o frete.' } } })
    const { result, rerender } = montar('ped-1')
    await act(() => result.current.executar({ tipo: 'validar', frete: null }))
    expect(result.current.erroFrete).toBe('Informe o frete.')

    rerender({ id: 'ped-2' })
    rerender({ id: 'ped-1' })

    expect(result.current.erroFrete).toBeNull()
  })

  it('deveNaoPostar_quandoNenhumPedidoSelecionado', async () => {
    const { mock } = fakeFetch({})
    const { result } = montar(null)

    await act(() => result.current.executar({ tipo: 'cancelar' }))

    expect(mock).not.toHaveBeenCalled()
  })
})
